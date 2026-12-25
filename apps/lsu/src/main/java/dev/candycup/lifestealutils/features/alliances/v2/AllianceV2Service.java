package dev.candycup.lifestealutils.features.alliances.v2;

import dev.candycup.lifestealutils.features.alliances.AllianceProfileCacheManager;
import dev.candycup.lifestealutils.gaia.GaiaApiClient;
import dev.candycup.lifestealutils.gaia.GaiaConsentController;
import dev.candycup.lifestealutils.gaia.modules.alliancesv2.AlliancesV2Module;
import dev.candycup.lifestealutils.gaia.modules.alliancesv2.AlliancesV2Module.ApiResult;
import dev.candycup.lifestealutils.gaia.modules.alliancesv2.AlliancesV2Module.BulkResult;
import dev.candycup.lifestealutils.gaia.modules.alliancesv2.AlliancesV2Module.InvitedPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Predicate;

import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.*;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Error;

public final class AllianceV2Service {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifestealutils/alliances/v2/service");
    private static final Map<String, Team> TEAMS = new LinkedHashMap<>();
    private static final Map<String, Alliance> ALLIANCES = new LinkedHashMap<>();
    private static final Map<String, String> KNOWN_PLAYER_NAMES_BY_UUID = new LinkedHashMap<>();
    private static final Map<String, String> KNOWN_PLAYER_UUIDS_BY_NAME = new HashMap<>();
    private static final Set<String> PENDING_NAME_LOOKUPS = new HashSet<>();
    private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "lsu-alliance-sync");
        thread.setDaemon(true);
        return thread;
    });
    private static final String FALLBACK_PLAYER_NAME = "You";
    private static final int ID_LENGTH = 3;
    private static final SecureRandom COLOR_RANDOM = new SecureRandom();
    private static final int MIN_RANDOM_COLOR_CHANNEL = 0x60;

    private static String actingPlayerUuid = "";
    private static boolean actingPlayerExplicit = false;
    private static long profileRevision = 0L;
    private static long stateEpoch = 0L;
    private static long stateVersion = 0L;
    private static boolean syncInFlight = false;
    private static boolean refreshQueued = false;

    private AllianceV2Service() {
    }


    public static synchronized void reset() {
        stateEpoch++;
        stateVersion++;
        syncInFlight = false;
        refreshQueued = false;
        PENDING_NAME_LOOKUPS.clear();
        TEAMS.clear();
        ALLIANCES.clear();
        KNOWN_PLAYER_NAMES_BY_UUID.clear();
        KNOWN_PLAYER_UUIDS_BY_NAME.clear();
        actingPlayerUuid = "";
        actingPlayerExplicit = false;
        profileRevision++;
    }

    public static synchronized long getProfileRevision() {
        return profileRevision;
    }

    public static synchronized void requestRefresh() {
        if (!GaiaConsentController.isGaiaAdvancedFeaturesEnabled()) {
            return;
        }
        refreshQueued = true;
        startSyncIfIdle();
    }

    public static synchronized void applyGatewayEvent(String type, String teamId, String allianceId) {
        if (type == null || !(type.startsWith("alliance_v2.team.") || type.startsWith("alliance_v2.alliance."))) {
            return;
        }
        if (type.equals("alliance_v2.team.deleted") && teamId != null) {
            removeTeam(teamId.trim());
        } else if (type.equals("alliance_v2.alliance.deleted") && allianceId != null) {
            removeAlliance(allianceId.trim());
        }
        requestRefresh();
    }

    private static void startSyncIfIdle() {
        if (syncInFlight || !refreshQueued) {
            return;
        }
        refreshQueued = false;
        if (!GaiaConsentController.isGaiaAdvancedFeaturesEnabled()) {
            return;
        }
        syncInFlight = true;
        long epoch = stateEpoch;
        long version = stateVersion;
        try {
            SYNC_EXECUTOR.execute(() -> performRemoteSync(epoch, version));
        } catch (RuntimeException e) {
            syncInFlight = false;
            LOGGER.warn("Could not start alliance sync", e);
        }
    }

    private static void performRemoteSync(long epoch, long version) {
        List<Team> teams = null;
        List<Alliance> alliances = null;
        try {
            ApiResult<List<Team>> teamsResult = api().listTeams();
            if (teamsResult.success()) {
                ApiResult<List<Alliance>> alliancesResult = api().listAlliances();
                if (alliancesResult.success()) {
                    teams = teamsResult.value();
                    alliances = alliancesResult.value();
                }
            }
        } catch (Throwable e) {
            LOGGER.warn("Alliance sync failed", e);
        }
        synchronized (AllianceV2Service.class) {
            if (epoch != stateEpoch) {
                return;
            }
            syncInFlight = false;
            if (teams != null && alliances != null) {
                if (version == stateVersion) {
                    applyRemoteSnapshot(teams, alliances);
                } else {
                    refreshQueued = true;
                }
            }
            startSyncIfIdle();
        }
    }

    private static void applyRemoteSnapshot(List<Team> remoteTeams, List<Alliance> remoteAlliances) {
        Map<String, Team> nextTeams = new LinkedHashMap<>();
        for (Team team : remoteTeams) {
            if (team != null && team.id != null && !team.id.isBlank()) {
                normalizeTeam(team);
                nextTeams.put(team.id, team);
                ensureTeamProfiles(team);
            }
        }
        Map<String, Alliance> nextAlliances = new LinkedHashMap<>();
        for (Alliance alliance : remoteAlliances) {
            if (alliance != null && alliance.id != null && !alliance.id.isBlank()) {
                normalizeAlliance(alliance);
                nextAlliances.put(alliance.id, alliance);
                ensureAllianceProfiles(alliance);
            }
        }
        if (TEAMS.equals(nextTeams) && ALLIANCES.equals(nextAlliances)) {
            return;
        }
        TEAMS.clear();
        TEAMS.putAll(nextTeams);
        ALLIANCES.clear();
        ALLIANCES.putAll(nextAlliances);
        markChanged();
    }


    public static synchronized void refreshKnownPlayers() {
        ensureActingPlayerInitialized();
        rememberOnlinePlayers();
        TEAMS.values().forEach(AllianceV2Service::ensureTeamProfiles);
        ALLIANCES.values().forEach(AllianceV2Service::ensureAllianceProfiles);
    }

    public static synchronized String getActingPlayerUuid() {
        ensureActingPlayerInitialized();
        return actingPlayerUuid;
    }

    public static synchronized String getActingPlayerName() {
        return playerName(getActingPlayerUuid());
    }

    public static synchronized void setActingPlayer(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized != null) {
            ensureProfile(normalized);
            actingPlayerUuid = normalized;
            actingPlayerExplicit = true;
        }
    }

    public static synchronized List<PlayerIdentity> listKnownPlayers() {
        refreshKnownPlayers();
        List<PlayerIdentity> out = new ArrayList<>();
        KNOWN_PLAYER_NAMES_BY_UUID.forEach((uuid, name) -> out.add(new PlayerIdentity(uuid, name)));
        out.sort(Comparator.comparing((PlayerIdentity p) -> p.name().toLowerCase(Locale.ROOT))
                .thenComparing(PlayerIdentity::uuid));
        return out;
    }

    public static synchronized PlayerIdentity addSimulatedPlayer(String name) {
        return resolvePlayer(name);
    }

    private static void ensureActingPlayerInitialized() {
        if (!actingPlayerExplicit) {
            rememberMinecraftPlayer();
        }
        if (!actingPlayerUuid.isBlank()) {
            return;
        }
        String uuid = syntheticUuidFor(FALLBACK_PLAYER_NAME.toLowerCase(Locale.ROOT));
        rememberProfile(FALLBACK_PLAYER_NAME, uuid);
        actingPlayerUuid = uuid;
    }

    private static void rememberMinecraftPlayer() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || !minecraft.isSameThread() || minecraft.player == null) {
                return;
            }
            PlayerIdentity self = rememberProfile(minecraft.player.getName().getString(),
                    minecraft.player.getUUID().toString());
            if (self != null && !actingPlayerExplicit) {
                actingPlayerUuid = self.uuid();
            }
        } catch (Throwable e) {
            LOGGER.debug("Could not read local player", e);
        }
    }

    private static void rememberOnlinePlayers() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || !minecraft.isSameThread() || minecraft.getConnection() == null) {
                return;
            }
            for (PlayerInfo playerInfo : minecraft.getConnection().getOnlinePlayers()) {
                if (playerInfo == null) {
                    continue;
                }
                //? if >1.21.8 {
                String name = playerInfo.getProfile().name();
                String uuid = playerInfo.getProfile().id().toString();
                //?} else {
                /*String name = playerInfo.getProfile().getName();
                String uuid = playerInfo.getProfile().getId().toString();
                 *///?}
                rememberProfile(name, uuid);
            }
        } catch (Throwable e) {
            LOGGER.debug("Could not read online players", e);
        }
    }

    private static PlayerIdentity rememberProfile(String name, String uuid) {
        String normalizedUuid = normalizeUuid(uuid);
        if (normalizedUuid == null) {
            return null;
        }
        String cleanedName = cleanPlayerName(name);
        if (cleanedName == null) {
            cleanedName = normalizedUuid.substring(0, 8);
        }
        String previous = KNOWN_PLAYER_NAMES_BY_UUID.put(normalizedUuid, cleanedName);
        if (previous != null) {
            KNOWN_PLAYER_UUIDS_BY_NAME.remove(previous.toLowerCase(Locale.ROOT), normalizedUuid);
        }
        KNOWN_PLAYER_UUIDS_BY_NAME.put(cleanedName.toLowerCase(Locale.ROOT), normalizedUuid);
        if (!cleanedName.equals(previous)) {
            profileRevision++;
        }
        return new PlayerIdentity(normalizedUuid, cleanedName);
    }

    private static PlayerIdentity ensureProfile(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null) {
            return null;
        }
        String cached = AllianceProfileCacheManager.getCachedNameByUuid(normalized);
        if (cached != null && !cached.isBlank()) {
            return rememberProfile(cached, normalized);
        }
        String known = KNOWN_PLAYER_NAMES_BY_UUID.get(normalized);
        String fallback = normalized.substring(0, 8);
        if (known == null || known.equals(fallback)) {
            queueNameLookupForUuidSafely(normalized);
        }
        return known == null ? rememberProfile(fallback, normalized) : new PlayerIdentity(normalized, known);
    }

    private static String cleanPlayerName(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        return trimmed.isBlank() || trimmed.length() > PLAYER_NAME_MAX_LENGTH ? null : trimmed;
    }

    public static synchronized PlayerIdentity resolvePlayer(String nameOrUuid) {
        ensureActingPlayerInitialized();
        rememberOnlinePlayers();
        if (nameOrUuid == null || nameOrUuid.isBlank()) {
            return null;
        }
        String trimmed = nameOrUuid.trim();
        if (normalizeUuid(trimmed) != null) {
            return ensureProfile(trimmed);
        }
        String name = cleanPlayerName(trimmed);
        if (name == null) {
            return null;
        }
        String key = name.toLowerCase(Locale.ROOT);
        String cachedUuid = normalizeUuid(AllianceProfileCacheManager.getCachedUuidByName(name));
        if (cachedUuid != null) {
            String cachedName = AllianceProfileCacheManager.getCachedNameByUuid(cachedUuid);
            return rememberProfile(cachedName == null ? name : cachedName, cachedUuid);
        }
        String synthetic = syntheticUuidFor(key);
        String knownUuid = KNOWN_PLAYER_UUIDS_BY_NAME.get(key);
        if (knownUuid != null) {
            PlayerIdentity identity = new PlayerIdentity(knownUuid,
                    KNOWN_PLAYER_NAMES_BY_UUID.getOrDefault(knownUuid, name));
            if (knownUuid.equals(synthetic)) {
                scheduleNameLookup(name);
            }
            return identity;
        }
        PlayerIdentity identity = rememberProfile(name, synthetic);
        scheduleNameLookup(name);
        return identity;
    }

    private static String syntheticUuidFor(String lowercaseNameKey) {
        return UUID.nameUUIDFromBytes(("lifestealutils-v2:" + lowercaseNameKey)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static void queueNameLookupForUuidSafely(String uuid) {
        try {
            AllianceProfileCacheManager.queueNameLookupForUuid(uuid);
        } catch (Throwable e) {
            LOGGER.debug("Could not queue name lookup", e);
        }
    }

    private static void scheduleNameLookup(String lookupName) {
        String key = lookupName.toLowerCase(Locale.ROOT);
        if (!PENDING_NAME_LOOKUPS.add(key)) {
            return;
        }
        long epoch = stateEpoch;
        try {
            AllianceProfileCacheManager.lookupUuidByNameAsync(lookupName).whenComplete((found, error) -> {
                synchronized (AllianceV2Service.class) {
                    if (epoch == stateEpoch) {
                        PENDING_NAME_LOOKUPS.remove(key);
                        applyResolvedProfile(lookupName, syntheticUuidFor(key), found);
                    }
                }
            });
        } catch (Throwable e) {
            PENDING_NAME_LOOKUPS.remove(key);
            LOGGER.debug("Could not look up player", e);
        }
    }

    static synchronized void applyResolvedProfile(String lookupName, String syntheticUuid, String foundUuid) {
        String resolved = normalizeUuid(foundUuid);
        if (resolved == null) {
            return;
        }
        String canonical = AllianceProfileCacheManager.getCachedNameByUuid(resolved);
        migratePlayerUuid(syntheticUuid, resolved);
        rememberProfile(canonical == null ? lookupName : canonical, resolved);
    }

    private static void migratePlayerUuid(String oldUuid, String newUuid) {
        if (oldUuid == null || oldUuid.equals(newUuid) || !KNOWN_PLAYER_NAMES_BY_UUID.containsKey(oldUuid)) {
            return;
        }
        Function<String, String> swap = uuid -> oldUuid.equals(uuid) ? newUuid : uuid;
        for (Team team : TEAMS.values()) {
            team.leaderUuid = swap.apply(team.leaderUuid);
            team.memberUuids.replaceAll(swap::apply);
            team.pendingPlayerInvites.forEach(invite -> {
                invite.playerUuid = swap.apply(invite.playerUuid);
                invite.invitedByUuid = swap.apply(invite.invitedByUuid);
            });
            normalizeTeam(team);
            Set<String> seen = new HashSet<>(team.memberUuids);
            team.pendingPlayerInvites.removeIf(invite -> !seen.add(invite.playerUuid));
        }
        for (Alliance alliance : ALLIANCES.values()) {
            alliance.ownerUuid = swap.apply(alliance.ownerUuid);
            alliance.individualMemberUuids.replaceAll(swap::apply);
            alliance.pendingTeamInvites.forEach(i -> i.invitedByUuid = swap.apply(i.invitedByUuid));
            alliance.pendingPlayerInvites.forEach(invite -> {
                invite.playerUuid = swap.apply(invite.playerUuid);
                invite.invitedByUuid = swap.apply(invite.invitedByUuid);
            });
            normalizeAlliance(alliance);
            Set<String> seen = new HashSet<>(alliance.individualMemberUuids);
            alliance.pendingPlayerInvites.removeIf(invite -> !seen.add(invite.playerUuid));
        }
        actingPlayerUuid = swap.apply(actingPlayerUuid);
        String oldName = KNOWN_PLAYER_NAMES_BY_UUID.remove(oldUuid);
        KNOWN_PLAYER_UUIDS_BY_NAME.remove(oldName.toLowerCase(Locale.ROOT), oldUuid);
        markChanged();
    }

    public static synchronized String playerName(String uuid) {
        PlayerIdentity identity = ensureProfile(uuid);
        if (identity != null) {
            return identity.name();
        }
        return uuid == null ? "" : uuid;
    }


    public static Result createTeam(String name) {
        String cleaned = trimName(name);
        Error error = validateName(cleaned, TEAM_NAME_MAX_LENGTH);
        if (error != Error.NONE) {
            return Result.failure(error);
        }
        return submitTeam(() -> api().createTeam(cleaned));
    }

    public static Result renameTeam(String teamId, String newName) {
        String cleaned = trimName(newName);
        Error error = validateName(cleaned, TEAM_NAME_MAX_LENGTH);
        if (error != Error.NONE) {
            return Result.failure(error);
        }
        return teamAction(teamId, id -> api().updateTeam(id, cleaned));
    }

    public static Result invitePlayerToTeam(String teamId, String nameOrUuid) {
        if (!isValidPlayerInput(nameOrUuid)) {
            return Result.failure(Error.PLAYER_NOT_FOUND);
        }
        String input = nameOrUuid.trim();
        Result result = teamAction(teamId, id -> api().invitePlayerToTeam(id, input));
        learnInvitedName(result, input);
        return result;
    }

    public static BulkInviteResult invitePlayersToTeam(String teamId, List<String> playerNames) {
        String id = cleanId(teamId);
        if (id == null) {
            return BulkInviteResult.failure(Error.TEAM_NOT_FOUND);
        }
        List<String> inputs = cleanInviteInputs(playerNames);
        if (inputs.isEmpty()) {
            return BulkInviteResult.ok(0, 0);
        }
        long epoch = currentEpoch();
        ApiResult<BulkResult<Team>> result = api().bulkInvitePlayersToTeam(id, inputs);
        if (!result.success()) {
            return BulkInviteResult.failure(result.error());
        }
        BulkResult<Team> bulk = result.value();
        synchronized (AllianceV2Service.class) {
            if (epoch == stateEpoch) {
                cacheTeam(bulk.entity());
                rememberInvitedPlayers(bulk.invitedPlayers());
            }
        }
        return BulkInviteResult.ok(bulk.invited(), bulk.skipped());
    }

    public static Result cancelTeamInvite(String teamId, String playerUuid) {
        return withUuid(playerUuid, uuid -> teamAction(teamId, id -> api().cancelTeamInvite(id, uuid)));
    }

    public static Result acceptTeamInvite(String teamId) {
        return teamAction(teamId, id -> api().acceptTeamInvite(id));
    }

    public static Result denyTeamInvite(String teamId) {
        return teamAction(teamId, id -> api().denyTeamInvite(id));
    }

    public static Result kickTeamMember(String teamId, String playerUuid) {
        return withUuid(playerUuid, uuid -> teamAction(teamId, id -> api().kickTeamMember(id, uuid)));
    }

    public static Result leaveTeam(String teamId) {
        Result result = teamAction(teamId, id -> api().leaveTeam(id));
        requestRefresh();
        return result;
    }

    public static Result transferTeamLeadership(String teamId, String newLeaderUuid) {
        return withUuid(newLeaderUuid, uuid -> teamAction(teamId, id -> api().transferTeamLeadership(id, uuid)));
    }

    public static Result disbandTeam(String teamId) {
        String id = cleanId(teamId);
        if (id == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        long epoch = currentEpoch();
        ApiResult<Void> result = api().deleteTeam(id);
        if (!result.success()) {
            return Result.failure(result.error());
        }
        synchronized (AllianceV2Service.class) {
            if (epoch == stateEpoch) {
                removeTeam(id);
            }
        }
        return Result.ok();
    }


    public static Result createAlliance(String name) {
        return createAlliance(name, "", randomAllianceColor());
    }

    public static Result createAlliance(String name, String description, int color) {
        Error error = validateInfo(name, description, color);
        if (error != Error.NONE) {
            return Result.failure(error);
        }
        return submitAlliance(() -> api().createAlliance(trimName(name), trimName(description), color));
    }

    public static Result updateAllianceInfo(String allianceId, String name, String description, int color) {
        Error error = validateInfo(name, description, color);
        if (error != Error.NONE) {
            return Result.failure(error);
        }
        return allianceAction(allianceId,
                id -> api().updateAlliance(id, trimName(name), trimName(description), color));
    }

    public static Result inviteTeamToAlliance(String allianceId, String teamId) {
        return allianceTeamAction(allianceId, teamId, (a, t) -> api().inviteTeamToAlliance(a, t));
    }

    public static Result cancelAllianceTeamInvite(String allianceId, String teamId) {
        return allianceTeamAction(allianceId, teamId, (a, t) -> api().cancelAllianceTeamInvite(a, t));
    }

    public static Result acceptAllianceTeamInvite(String allianceId, String teamId) {
        return allianceTeamAction(allianceId, teamId, (a, t) -> api().acceptAllianceTeamInvite(a, t));
    }

    public static Result denyAllianceTeamInvite(String allianceId, String teamId) {
        return allianceTeamAction(allianceId, teamId, (a, t) -> api().denyAllianceTeamInvite(a, t));
    }

    public static Result leaveAllianceAsTeam(String allianceId, String teamId) {
        Result result = allianceTeamAction(allianceId, teamId, (a, t) -> api().leaveAllianceAsTeam(a, t));
        requestRefresh();
        return result;
    }

    public static Result removeTeamFromAlliance(String allianceId, String teamId) {
        return allianceTeamAction(allianceId, teamId, (a, t) -> api().removeTeamFromAlliance(a, t));
    }

    public static Result invitePlayerToAlliance(String allianceId, String nameOrUuid) {
        if (!isValidPlayerInput(nameOrUuid)) {
            return Result.failure(Error.PLAYER_NOT_FOUND);
        }
        String input = nameOrUuid.trim();
        Result result = allianceAction(allianceId, id -> api().invitePlayerToAlliance(id, input));
        learnInvitedName(result, input);
        return result;
    }

    public static BulkInviteResult invitePlayersToAlliance(String allianceId, List<String> playerNames) {
        String id = cleanId(allianceId);
        if (id == null) {
            return BulkInviteResult.failure(Error.ALLIANCE_NOT_FOUND);
        }
        List<String> inputs = cleanInviteInputs(playerNames);
        if (inputs.isEmpty()) {
            return BulkInviteResult.ok(0, 0);
        }
        long epoch = currentEpoch();
        ApiResult<BulkResult<Alliance>> result = api().bulkInvitePlayersToAlliance(id, inputs);
        if (!result.success()) {
            return BulkInviteResult.failure(result.error());
        }
        BulkResult<Alliance> bulk = result.value();
        synchronized (AllianceV2Service.class) {
            if (epoch == stateEpoch) {
                cacheAlliance(bulk.entity());
                rememberInvitedPlayers(bulk.invitedPlayers());
            }
        }
        return BulkInviteResult.ok(bulk.invited(), bulk.skipped());
    }

    public static Result cancelAlliancePlayerInvite(String allianceId, String playerUuid) {
        return withUuid(playerUuid,
                uuid -> allianceAction(allianceId, id -> api().cancelAlliancePlayerInvite(id, uuid)));
    }

    public static Result acceptAlliancePlayerInvite(String allianceId) {
        return allianceAction(allianceId, id -> api().acceptAlliancePlayerInvite(id));
    }

    public static Result denyAlliancePlayerInvite(String allianceId) {
        return allianceAction(allianceId, id -> api().denyAlliancePlayerInvite(id));
    }

    public static Result removeIndividualMember(String allianceId, String playerUuid) {
        return withUuid(playerUuid,
                uuid -> allianceAction(allianceId, id -> api().removeIndividualMember(id, uuid)));
    }

    public static Result leaveAllianceAsPlayer(String allianceId) {
        Result result = allianceAction(allianceId, id -> api().leaveAllianceAsPlayer(id));
        requestRefresh();
        return result;
    }

    public static Result deleteAlliance(String allianceId) {
        String id = cleanId(allianceId);
        if (id == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        long epoch = currentEpoch();
        ApiResult<Void> result = api().deleteAlliance(id);
        if (!result.success()) {
            return Result.failure(result.error());
        }
        synchronized (AllianceV2Service.class) {
            if (epoch == stateEpoch) {
                removeAlliance(id);
            }
        }
        return Result.ok();
    }


    public static synchronized List<Team> listTeams() {
        return teamsWhere(t -> true);
    }

    public static synchronized Team findTeamById(String teamId) {
        Team team = teamId == null ? null : TEAMS.get(teamId);
        return team == null ? null : team.copy();
    }

    public static synchronized boolean isTeamLeader(String teamId, String playerUuid) {
        Team team = TEAMS.get(teamId);
        String uuid = normalizeUuid(playerUuid);
        return team != null && uuid != null && team.leaderUuid.equals(uuid);
    }

    public static synchronized boolean isTeamMember(String teamId, String playerUuid) {
        Team team = TEAMS.get(teamId);
        String uuid = normalizeUuid(playerUuid);
        return team != null && uuid != null && team.memberUuids.contains(uuid);
    }

    public static synchronized int teamMemberCount(String teamId) {
        Team team = TEAMS.get(teamId);
        return team == null ? 0 : teamPlayers(team).size();
    }

    public static synchronized TeamPlayerInvite findTeamPlayerInvite(String teamId, String playerUuid) {
        Team team = TEAMS.get(teamId);
        String uuid = normalizeUuid(playerUuid);
        if (team == null || uuid == null) {
            return null;
        }
        return team.pendingPlayerInvites.stream().filter(i -> i.playerUuid.equals(uuid))
                .findFirst().map(TeamPlayerInvite::copy).orElse(null);
    }

    public static synchronized List<Team> listTeamsInvitingPlayer(String playerUuid) {
        String uuid = normalizeUuid(playerUuid);
        return teamsWhere(t -> t.pendingPlayerInvites.stream().anyMatch(i -> i.playerUuid.equals(uuid)));
    }

    public static synchronized List<Team> listTeamsLedBy(String playerUuid) {
        String uuid = normalizeUuid(playerUuid);
        return teamsWhere(t -> t.leaderUuid.equals(uuid));
    }

    public static synchronized List<Team> listTeamsForPlayer(String playerUuid) {
        String uuid = normalizeUuid(playerUuid);
        return teamsWhere(t -> t.memberUuids.contains(uuid));
    }


    public static synchronized List<Alliance> listAlliances() {
        return alliancesWhere(a -> true);
    }

    public static synchronized Alliance findAllianceById(String allianceId) {
        Alliance alliance = allianceId == null ? null : ALLIANCES.get(allianceId);
        return alliance == null ? null : alliance.copy();
    }

    public static synchronized boolean isAllianceOwner(String allianceId, String playerUuid) {
        Alliance alliance = ALLIANCES.get(allianceId);
        String uuid = normalizeUuid(playerUuid);
        return alliance != null && uuid != null && alliance.ownerUuid.equals(uuid);
    }

    public static synchronized boolean isAllianceIndividualMember(String allianceId, String playerUuid) {
        Alliance alliance = ALLIANCES.get(allianceId);
        String uuid = normalizeUuid(playerUuid);
        return alliance != null && uuid != null && alliance.individualMemberUuids.contains(uuid);
    }

    public static synchronized int allianceTeamCount(String allianceId) {
        Alliance alliance = ALLIANCES.get(allianceId);
        return alliance == null ? 0 : alliance.memberTeamIds.size();
    }

    public static synchronized int allianceIndividualMemberCount(String allianceId) {
        Alliance alliance = ALLIANCES.get(allianceId);
        return alliance == null ? 0 : individualPlayers(alliance).size();
    }

    public static synchronized int allianceUniquePlayerCount(String allianceId) {
        Alliance alliance = ALLIANCES.get(allianceId);
        if (alliance == null) {
            return 0;
        }
        Set<String> uuids = individualPlayers(alliance);
        for (String teamId : alliance.memberTeamIds) {
            Team team = TEAMS.get(teamId);
            if (team != null) {
                uuids.addAll(teamPlayers(team));
            }
        }
        return uuids.size();
    }

    public static synchronized AllianceTeamInvite findAllianceTeamInvite(String allianceId, String teamId) {
        Alliance alliance = ALLIANCES.get(allianceId);
        if (alliance == null || teamId == null) {
            return null;
        }
        return alliance.pendingTeamInvites.stream().filter(i -> i.teamId.equals(teamId))
                .findFirst().map(AllianceTeamInvite::copy).orElse(null);
    }

    public static synchronized AlliancePlayerInvite findAlliancePlayerInvite(String allianceId, String playerUuid) {
        Alliance alliance = ALLIANCES.get(allianceId);
        String uuid = normalizeUuid(playerUuid);
        if (alliance == null || uuid == null) {
            return null;
        }
        return alliance.pendingPlayerInvites.stream().filter(i -> i.playerUuid.equals(uuid))
                .findFirst().map(AlliancePlayerInvite::copy).orElse(null);
    }

    public static synchronized List<Alliance> listAlliancesForTeam(String teamId) {
        return alliancesWhere(a -> a.memberTeamIds.contains(teamId));
    }

    public static synchronized List<Alliance> listAlliancesInvitingTeam(String teamId) {
        return alliancesWhere(a -> a.pendingTeamInvites.stream().anyMatch(i -> i.teamId.equals(teamId)));
    }

    public static synchronized List<Alliance> listAlliancesInvitingPlayer(String playerUuid) {
        String uuid = normalizeUuid(playerUuid);
        return alliancesWhere(a -> a.pendingPlayerInvites.stream().anyMatch(i -> i.playerUuid.equals(uuid)));
    }

    public static synchronized List<Alliance> listAlliancesForPlayer(String playerUuid) {
        String uuid = normalizeUuid(playerUuid);
        if (uuid == null) {
            return new ArrayList<>();
        }
        return alliancesWhere(a -> uuid.equals(a.ownerUuid) || a.individualMemberUuids.contains(uuid)
                || a.memberTeamIds.stream().map(TEAMS::get)
                .anyMatch(t -> t != null && t.memberUuids.contains(uuid)));
    }

    private static List<Team> teamsWhere(Predicate<Team> filter) {
        List<Team> out = new ArrayList<>();
        TEAMS.values().stream().filter(filter).forEach(t -> out.add(t.copy()));
        out.sort(Comparator.comparing((Team t) -> t.name.toLowerCase(Locale.ROOT)).thenComparing(t -> t.id));
        return out;
    }

    private static List<Alliance> alliancesWhere(Predicate<Alliance> filter) {
        List<Alliance> out = new ArrayList<>();
        ALLIANCES.values().stream().filter(filter).forEach(a -> out.add(a.copy()));
        out.sort(Comparator.comparing((Alliance a) -> a.name.toLowerCase(Locale.ROOT)).thenComparing(a -> a.id));
        return out;
    }

    private static Set<String> teamPlayers(Team team) {
        Set<String> out = new HashSet<>(team.memberUuids);
        team.pendingPlayerInvites.forEach(i -> out.add(i.playerUuid));
        return out;
    }

    private static Set<String> individualPlayers(Alliance alliance) {
        Set<String> out = new HashSet<>(alliance.individualMemberUuids);
        alliance.pendingPlayerInvites.forEach(i -> out.add(i.playerUuid));
        return out;
    }


    private interface Call<T> {
        ApiResult<T> run();
    }

    private interface PairCall {
        ApiResult<Alliance> run(String allianceId, String teamId);
    }

    private static AlliancesV2Module api() {
        return GaiaApiClient.getInstance().alliancesV2();
    }

    private static synchronized long currentEpoch() {
        return stateEpoch;
    }

    private static Result submitTeam(Call<Team> call) {
        return submit(call, AllianceV2Service::cacheTeam);
    }

    private static Result submitAlliance(Call<Alliance> call) {
        return submit(call, AllianceV2Service::cacheAlliance);
    }

    private static <T> Result submit(Call<T> call, java.util.function.Consumer<T> cache) {
        long epoch = currentEpoch();
        ApiResult<T> result = call.run();
        if (!result.success()) {
            if (result.error() == Error.ALREADY_MEMBER) {
                requestRefresh();
            }
            return Result.failure(result.error());
        }
        synchronized (AllianceV2Service.class) {
            if (epoch == stateEpoch) {
                cache.accept(result.value());
            }
        }
        return Result.ok();
    }

    private static Result teamAction(String teamId, Function<String, ApiResult<Team>> call) {
        String id = cleanId(teamId);
        return id == null ? Result.failure(Error.TEAM_NOT_FOUND) : submitTeam(() -> call.apply(id));
    }

    private static Result allianceAction(String allianceId, Function<String, ApiResult<Alliance>> call) {
        String id = cleanId(allianceId);
        return id == null ? Result.failure(Error.ALLIANCE_NOT_FOUND) : submitAlliance(() -> call.apply(id));
    }

    private static Result allianceTeamAction(String allianceId, String teamId, PairCall call) {
        String team = cleanId(teamId);
        if (cleanId(allianceId) != null && team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        return allianceAction(allianceId, alliance -> call.run(alliance, team));
    }

    private static Result withUuid(String playerUuid, Function<String, Result> action) {
        String uuid = normalizeUuid(playerUuid);
        return uuid == null ? Result.failure(Error.INVALID_INPUT) : action.apply(uuid);
    }

    private static synchronized void learnInvitedName(Result result, String input) {
        if (result.success() && normalizeUuid(input) == null) {
            scheduleNameLookup(input);
        }
    }

    private static void rememberInvitedPlayers(List<InvitedPlayer> players) {
        for (InvitedPlayer player : players) {
            String uuid = normalizeUuid(player.playerUuid());
            if (uuid == null) {
                continue;
            }
            String name = cleanPlayerName(player.name());
            if (name == null || normalizeUuid(name) != null) {
                ensureProfile(uuid);
                continue;
            }
            migratePlayerUuid(syntheticUuidFor(name.toLowerCase(Locale.ROOT)), uuid);
            rememberProfile(name, uuid);
            AllianceProfileCacheManager.cache(name, uuid);
        }
    }


    private static void markChanged() {
        stateVersion++;
        profileRevision++;
    }

    private static void cacheTeam(Team team) {
        if (team == null || team.id == null || team.id.isBlank()) {
            return;
        }
        normalizeTeam(team);
        Team existing = TEAMS.get(team.id);
        if (team.equals(existing) || existing != null && existing.updatedAt > team.updatedAt) {
            return;
        }
        TEAMS.put(team.id, team);
        ensureTeamProfiles(team);
        markChanged();
    }

    private static void cacheAlliance(Alliance alliance) {
        if (alliance == null || alliance.id == null || alliance.id.isBlank()) {
            return;
        }
        normalizeAlliance(alliance);
        Alliance existing = ALLIANCES.get(alliance.id);
        if (alliance.equals(existing) || existing != null && existing.updatedAt > alliance.updatedAt) {
            return;
        }
        ALLIANCES.put(alliance.id, alliance);
        ensureAllianceProfiles(alliance);
        markChanged();
    }

    private static void removeTeam(String id) {
        boolean changed = TEAMS.remove(id) != null;
        long now = System.currentTimeMillis();
        for (Alliance alliance : ALLIANCES.values()) {
            boolean touched = alliance.memberTeamIds.removeIf(id::equals);
            touched |= alliance.pendingTeamInvites.removeIf(i -> id.equals(i.teamId));
            if (touched) {
                alliance.updatedAt = now;
                changed = true;
            }
        }
        if (changed) {
            markChanged();
        }
    }

    private static void removeAlliance(String id) {
        if (ALLIANCES.remove(id) != null) {
            markChanged();
        }
    }

    private static void ensureTeamProfiles(Team team) {
        ensureProfile(team.leaderUuid);
        team.memberUuids.forEach(AllianceV2Service::ensureProfile);
        team.pendingPlayerInvites.forEach(i -> {
            ensureProfile(i.playerUuid);
            ensureProfile(i.invitedByUuid);
        });
    }

    private static void ensureAllianceProfiles(Alliance alliance) {
        ensureProfile(alliance.ownerUuid);
        alliance.individualMemberUuids.forEach(AllianceV2Service::ensureProfile);
        alliance.pendingPlayerInvites.forEach(i -> {
            ensureProfile(i.playerUuid);
            ensureProfile(i.invitedByUuid);
        });
        alliance.pendingTeamInvites.forEach(i -> ensureProfile(i.invitedByUuid));
    }

    private static void normalizeTeam(Team team) {
        team.id = trimName(team.id);
        team.name = team.name == null ? "" : team.name;
        team.leaderUuid = normalizeUuidOrRaw(team.leaderUuid);
        team.memberUuids = normalizeList(team.memberUuids);
        if (team.pendingPlayerInvites == null) {
            team.pendingPlayerInvites = new ArrayList<>();
        }
        team.pendingPlayerInvites.removeIf(Objects::isNull);
        team.pendingPlayerInvites.forEach(i -> {
            i.playerUuid = normalizeUuidOrRaw(i.playerUuid);
            i.invitedByUuid = normalizeUuidOrRaw(i.invitedByUuid);
        });
    }

    private static void normalizeAlliance(Alliance alliance) {
        alliance.id = trimName(alliance.id);
        alliance.name = alliance.name == null ? "" : alliance.name;
        alliance.description = alliance.description == null ? "" : alliance.description;
        alliance.ownerUuid = normalizeUuidOrRaw(alliance.ownerUuid);
        alliance.memberTeamIds = normalizeList(alliance.memberTeamIds);
        alliance.individualMemberUuids = normalizeList(alliance.individualMemberUuids);
        if (alliance.pendingTeamInvites == null) {
            alliance.pendingTeamInvites = new ArrayList<>();
        }
        alliance.pendingTeamInvites.removeIf(Objects::isNull);
        alliance.pendingTeamInvites.forEach(i -> {
            i.teamId = trimName(i.teamId);
            i.invitedByUuid = normalizeUuidOrRaw(i.invitedByUuid);
        });
        if (alliance.pendingPlayerInvites == null) {
            alliance.pendingPlayerInvites = new ArrayList<>();
        }
        alliance.pendingPlayerInvites.removeIf(Objects::isNull);
        alliance.pendingPlayerInvites.forEach(i -> {
            i.playerUuid = normalizeUuidOrRaw(i.playerUuid);
            i.invitedByUuid = normalizeUuidOrRaw(i.invitedByUuid);
        });
    }

    private static List<String> normalizeList(List<String> values) {
        Set<String> out = new LinkedHashSet<>();
        if (values != null) {
            for (String value : values) {
                String normalized = normalizeUuidOrRaw(value);
                if (!normalized.isBlank()) {
                    out.add(normalized);
                }
            }
        }
        return new ArrayList<>(out);
    }


    private static List<String> cleanInviteInputs(List<String> inputs) {
        List<String> out = new ArrayList<>();
        if (inputs != null) {
            for (String input : inputs) {
                if (input != null && !input.isBlank()) {
                    out.add(input.trim());
                }
            }
        }
        return out;
    }

    private static String cleanId(String id) {
        String trimmed = trimName(id);
        return trimmed.length() == ID_LENGTH && trimmed.matches("[A-Za-z0-9]+") ? trimmed : null;
    }

    public static Error validateTeamName(String name, String ignoreTeamId) {
        return validateName(trimName(name), TEAM_NAME_MAX_LENGTH);
    }

    public static Error validateAllianceName(String name, String ignoreAllianceId) {
        return validateName(trimName(name), ALLIANCE_NAME_MAX_LENGTH);
    }

    public static Error validateAllianceDescription(String description) {
        return trimName(description).length() > ALLIANCE_DESCRIPTION_MAX_LENGTH
                ? Error.INVALID_DESCRIPTION : Error.NONE;
    }

    public static boolean isValidPlayerInput(String input) {
        return input != null && !input.isBlank()
                && (normalizeUuid(input.trim()) != null || cleanPlayerName(input) != null);
    }

    private static Error validateInfo(String name, String description, int color) {
        Error error = validateName(trimName(name), ALLIANCE_NAME_MAX_LENGTH);
        if (error == Error.NONE) {
            error = validateAllianceDescription(description);
        }
        if (error == Error.NONE && (color < 0 || color > 0xFFFFFF)) {
            error = Error.INVALID_COLOR;
        }
        return error;
    }

    private static String trimName(String name) {
        return name == null ? "" : name.trim();
    }

    private static Error validateName(String cleanedName, int maxLength) {
        if (cleanedName.isBlank()) {
            return Error.INVALID_NAME;
        }
        return cleanedName.length() > maxLength ? Error.NAME_TOO_LONG : Error.NONE;
    }

    private static int randomAllianceColor() {
        int color = 0;
        for (int i = 0; i < 3; i++) {
            color = (color << 8) | (MIN_RANDOM_COLOR_CHANNEL + COLOR_RANDOM.nextInt(256 - MIN_RANDOM_COLOR_CHANNEL));
        }
        return color;
    }

    private static String normalizeUuid(String uuidLike) {
        return AllianceProfileCacheManager.normalizeUuid(uuidLike);
    }

    private static String normalizeUuidOrRaw(String uuidLike) {
        String normalized = normalizeUuid(uuidLike);
        return normalized != null ? normalized : trimName(uuidLike);
    }
}