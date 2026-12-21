package dev.candycup.lifestealutils.features.alliances.v2;

import dev.candycup.lifestealutils.features.alliances.AllianceProfileCacheManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.ALLIANCE_DESCRIPTION_MAX_LENGTH;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.ALLIANCE_NAME_MAX_LENGTH;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Alliance;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AlliancePlayerInvite;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AllianceTeamInvite;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.BulkInviteResult;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Error;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.PLAYER_NAME_MAX_LENGTH;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.PlayerIdentity;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Result;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.TEAM_NAME_MAX_LENGTH;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Team;
import static dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.TeamPlayerInvite;

public final class AllianceV2Service {
    private static final Map<String, Team> TEAMS = new LinkedHashMap<>();
    private static final Map<String, Alliance> ALLIANCES = new LinkedHashMap<>();
    private static final Map<String, String> KNOWN_PLAYER_NAMES_BY_UUID = new LinkedHashMap<>();
    private static final Map<String, String> KNOWN_PLAYER_UUIDS_BY_NAME = new HashMap<>();
    private static final Set<String> PENDING_NAME_LOOKUPS = new HashSet<>();
    private static final String FALLBACK_PLAYER_NAME = "You";
    private static final String ID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int ID_LENGTH = 3;
    private static final SecureRandom ID_RANDOM = new SecureRandom();
    private static final int MIN_RANDOM_COLOR_CHANNEL = 0x60;

    private static String actingPlayerUuid = "";
    private static boolean actingPlayerExplicit = false;
    private static long profileRevision = 0L;
    private static long stateEpoch = 0L;


    private AllianceV2Service() {
    }

    public static synchronized void reset() {
        stateEpoch++;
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

    public static synchronized void refreshKnownPlayers() {
        ensureActingPlayerInitialized();
        rememberMinecraftPlayer();
        rememberOnlinePlayers();
        for (Team team : TEAMS.values()) {
            ensureProfile(team.leaderUuid);
            for (String uuid : team.memberUuids) {
                ensureProfile(uuid);
            }
            for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
                ensureProfile(invite.playerUuid);
                ensureProfile(invite.invitedByUuid);
            }
        }
        for (Alliance alliance : ALLIANCES.values()) {
            ensureProfile(alliance.ownerUuid);
            for (String uuid : alliance.individualMemberUuids) {
                ensureProfile(uuid);
            }
            for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
                ensureProfile(invite.playerUuid);
                ensureProfile(invite.invitedByUuid);
            }
            for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
                ensureProfile(invite.invitedByUuid);
            }
        }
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
        if (normalized == null) {
            return;
        }
        ensureProfile(normalized);
        actingPlayerUuid = normalized;
        actingPlayerExplicit = true;
    }

    public static synchronized List<PlayerIdentity> listKnownPlayers() {
        refreshKnownPlayers();
        ArrayList<PlayerIdentity> out = new ArrayList<>();
        for (Map.Entry<String, String> entry : KNOWN_PLAYER_NAMES_BY_UUID.entrySet()) {
            out.add(new PlayerIdentity(entry.getKey(), entry.getValue()));
        }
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
        if (actingPlayerUuid != null && !actingPlayerUuid.isBlank()) {
            return;
        }
        String fallbackUuid = UUID.nameUUIDFromBytes(("lifestealutils-v2:" + FALLBACK_PLAYER_NAME.toLowerCase(Locale.ROOT))
                .getBytes(StandardCharsets.UTF_8)).toString();
        rememberProfile(FALLBACK_PLAYER_NAME, fallbackUuid);
        actingPlayerUuid = fallbackUuid;
    }

    private static void rememberMinecraftPlayer() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null) {
                return;
            }
            String uuid = normalizeUuid(minecraft.player.getUUID().toString());
            if (uuid == null) {
                return;
            }
            String name = minecraft.player.getName().getString();
            rememberProfile(name, uuid);
            if (!actingPlayerExplicit) {
                actingPlayerUuid = uuid;
            }
        } catch (Throwable ignored) {
        }
    }

    private static void rememberOnlinePlayers() {
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.getConnection() == null) {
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
        } catch (Throwable ignored) {
        }
    }

    private static PlayerIdentity rememberProfile(String name, String uuid) {
        String normalizedUuid = normalizeUuid(uuid);
        String cleanedName = cleanPlayerName(name);
        if (normalizedUuid == null) {
            return null;
        }
        if (cleanedName == null) {
            cleanedName = normalizedUuid.substring(0, 8);
        }
        String previousName = KNOWN_PLAYER_NAMES_BY_UUID.put(normalizedUuid, cleanedName);
        if (previousName != null) {
            String previousKey = previousName.toLowerCase(Locale.ROOT);
            if (Objects.equals(KNOWN_PLAYER_UUIDS_BY_NAME.get(previousKey), normalizedUuid)) {
                KNOWN_PLAYER_UUIDS_BY_NAME.remove(previousKey);
            }
        }
        KNOWN_PLAYER_UUIDS_BY_NAME.put(cleanedName.toLowerCase(Locale.ROOT), normalizedUuid);
        if (previousName == null || !previousName.equals(cleanedName)) {
            profileRevision++;
        }
        return new PlayerIdentity(normalizedUuid, cleanedName);
    }

    private static PlayerIdentity ensureProfile(String uuid) {
        String normalizedUuid = normalizeUuid(uuid);
        if (normalizedUuid == null) {
            return null;
        }
        String cached = AllianceProfileCacheManager.getCachedNameByUuid(normalizedUuid);
        if (cached != null && !cached.isBlank()) {
            return rememberProfile(cached, normalizedUuid);
        }
        String known = KNOWN_PLAYER_NAMES_BY_UUID.get(normalizedUuid);
        if (known != null && !known.isBlank()) {
            return new PlayerIdentity(normalizedUuid, known);
        }
        String fallback = normalizedUuid.substring(0, 8);
        rememberProfile(fallback, normalizedUuid);
        return new PlayerIdentity(normalizedUuid, fallback);
    }

    private static String cleanPlayerName(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        if (trimmed.isBlank() || trimmed.length() > PLAYER_NAME_MAX_LENGTH) {
            return null;
        }
        return trimmed;
    }

    public static synchronized PlayerIdentity resolvePlayer(String nameOrUuid) {
        ensureActingPlayerInitialized();
        rememberMinecraftPlayer();
        rememberOnlinePlayers();

        if (nameOrUuid == null) {
            return null;
        }
        String trimmed = nameOrUuid.trim();
        if (trimmed.isBlank()) {
            return null;
        }

        String normalizedUuid = normalizeUuid(trimmed);
        if (normalizedUuid != null) {
            String cachedName = AllianceProfileCacheManager.getCachedNameByUuid(normalizedUuid);
            if (cachedName != null && !cachedName.isBlank()) {
                return rememberProfile(cachedName, normalizedUuid);
            }
            String knownName = KNOWN_PLAYER_NAMES_BY_UUID.get(normalizedUuid);
            if (knownName != null && !knownName.isBlank()) {
                queueNameLookupForUuidSafely(normalizedUuid);
                return new PlayerIdentity(normalizedUuid, knownName);
            }
            queueNameLookupForUuidSafely(normalizedUuid);
            return rememberProfile(normalizedUuid.substring(0, 8), normalizedUuid);
        }

        String cleanedName = cleanPlayerName(trimmed);
        if (cleanedName == null) {
            return null;
        }
        String key = cleanedName.toLowerCase(Locale.ROOT);
        String cachedUuid = normalizeUuid(AllianceProfileCacheManager.getCachedUuidByName(cleanedName));
        if (cachedUuid != null) {
            String cachedName = AllianceProfileCacheManager.getCachedNameByUuid(cachedUuid);
            return rememberProfile(cachedName == null || cachedName.isBlank() ? cleanedName : cachedName, cachedUuid);
        }
        String knownUuid = KNOWN_PLAYER_UUIDS_BY_NAME.get(key);
        if (knownUuid != null) {
            String knownName = KNOWN_PLAYER_NAMES_BY_UUID.get(knownUuid);
            return new PlayerIdentity(knownUuid, knownName == null ? cleanedName : knownName);
        }

        String syntheticUuid = UUID.nameUUIDFromBytes(("lifestealutils-v2:" + key)
                .getBytes(StandardCharsets.UTF_8)).toString();
        PlayerIdentity identity = rememberProfile(cleanedName, syntheticUuid);
        scheduleNameLookup(key, cleanedName, syntheticUuid);
        return identity;
    }

    private static void queueNameLookupForUuidSafely(String uuid) {
        try {
            AllianceProfileCacheManager.queueNameLookupForUuid(uuid);
        } catch (Throwable ignored) {
        }
    }

    private static void scheduleNameLookup(String nameKey, String lookupName, String syntheticUuid) {
        if (!PENDING_NAME_LOOKUPS.add(nameKey)) {
            return;
        }
        long epoch = stateEpoch;
        try {
            AllianceProfileCacheManager.lookupUuidByNameAsync(lookupName).whenComplete((foundUuid, error) -> {
                synchronized (AllianceV2Service.class) {
                    if (epoch != stateEpoch) {
                        return;
                    }
                    PENDING_NAME_LOOKUPS.remove(nameKey);
                    applyResolvedProfile(lookupName, syntheticUuid, foundUuid);
                }
            });
        } catch (Throwable ignored) {
            PENDING_NAME_LOOKUPS.remove(nameKey);
        }
    }

    static synchronized void applyResolvedProfile(String lookupName, String syntheticUuid, String foundUuid) {
        String resolvedUuid = normalizeUuid(foundUuid);
        if (resolvedUuid == null) {
            return;
        }
        String canonicalName = AllianceProfileCacheManager.getCachedNameByUuid(resolvedUuid);
        if (canonicalName == null || canonicalName.isBlank()) {
            canonicalName = lookupName;
        }
        if (!resolvedUuid.equals(syntheticUuid)) {
            migratePlayerUuid(syntheticUuid, resolvedUuid);
        }
        rememberProfile(canonicalName, resolvedUuid);
    }

    private static void migratePlayerUuid(String oldUuid, String newUuid) {
        if (oldUuid == null || newUuid == null || oldUuid.equals(newUuid)) {
            return;
        }
        for (Team team : TEAMS.values()) {
            if (oldUuid.equals(team.leaderUuid)) {
                team.leaderUuid = newUuid;
            }
            replaceUuid(team.memberUuids, oldUuid, newUuid);
            Set<String> seen = new HashSet<>();
            Iterator<TeamPlayerInvite> iterator = team.pendingPlayerInvites.iterator();
            while (iterator.hasNext()) {
                TeamPlayerInvite invite = iterator.next();
                if (oldUuid.equals(invite.playerUuid)) {
                    invite.playerUuid = newUuid;
                }
                if (oldUuid.equals(invite.invitedByUuid)) {
                    invite.invitedByUuid = newUuid;
                }
                if (team.memberUuids.contains(invite.playerUuid) || !seen.add(invite.playerUuid)) {
                    iterator.remove();
                }
            }
        }
        for (Alliance alliance : ALLIANCES.values()) {
            if (oldUuid.equals(alliance.ownerUuid)) {
                alliance.ownerUuid = newUuid;
            }
            replaceUuid(alliance.individualMemberUuids, oldUuid, newUuid);
            Set<String> seen = new HashSet<>();
            Iterator<AlliancePlayerInvite> playerIterator = alliance.pendingPlayerInvites.iterator();
            while (playerIterator.hasNext()) {
                AlliancePlayerInvite invite = playerIterator.next();
                if (oldUuid.equals(invite.playerUuid)) {
                    invite.playerUuid = newUuid;
                }
                if (oldUuid.equals(invite.invitedByUuid)) {
                    invite.invitedByUuid = newUuid;
                }
                if (alliance.individualMemberUuids.contains(invite.playerUuid) || !seen.add(invite.playerUuid)) {
                    playerIterator.remove();
                }
            }
            for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
                if (oldUuid.equals(invite.invitedByUuid)) {
                    invite.invitedByUuid = newUuid;
                }
            }
        }
        if (oldUuid.equals(actingPlayerUuid)) {
            actingPlayerUuid = newUuid;
        }
        String oldName = KNOWN_PLAYER_NAMES_BY_UUID.remove(oldUuid);
        if (oldName != null) {
            String oldKey = oldName.toLowerCase(Locale.ROOT);
            if (oldUuid.equals(KNOWN_PLAYER_UUIDS_BY_NAME.get(oldKey))) {
                KNOWN_PLAYER_UUIDS_BY_NAME.remove(oldKey);
            }
        }
        profileRevision++;
    }

    private static void replaceUuid(List<String> uuids, String oldUuid, String newUuid) {
        int oldIndex = uuids.indexOf(oldUuid);
        if (oldIndex < 0) {
            return;
        }
        int newIndex = uuids.indexOf(newUuid);
        if (newIndex >= 0) {
            uuids.remove(oldIndex);
        } else {
            uuids.set(oldIndex, newUuid);
        }
    }

    public static synchronized String playerName(String uuid) {
        String normalized = normalizeUuid(uuid);
        if (normalized == null) {
            return uuid == null ? "" : uuid;
        }
        String cached = AllianceProfileCacheManager.getCachedNameByUuid(normalized);
        if (cached != null && !cached.isBlank()) {
            rememberProfile(cached, normalized);
            return cached;
        }
        String known = KNOWN_PLAYER_NAMES_BY_UUID.get(normalized);
        if (known != null && !known.isBlank()) {
            return known;
        }
        PlayerIdentity ensured = ensureProfile(normalized);
        return ensured == null ? normalized.substring(0, 8) : ensured.name();
    }

    public static synchronized List<Team> listTeams() {
        ArrayList<Team> out = new ArrayList<>(TEAMS.values());
        out.sort(Comparator.comparing((Team t) -> t.name.toLowerCase(Locale.ROOT))
                .thenComparing(t -> t.id));
        return out;
    }

    public static synchronized Team findTeamById(String teamId) {
        if (teamId == null || teamId.isBlank()) {
            return null;
        }
        return TEAMS.get(teamId);
    }

    public static synchronized Team findTeamByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String needle = name.trim();
        for (Team team : TEAMS.values()) {
            if (team.name.equalsIgnoreCase(needle)) {
                return team;
            }
        }
        return null;
    }

    public static synchronized Result createTeam(String name) {
        ensureActingPlayerInitialized();
        String cleaned = trimName(name);
        Error nameError = validateName(cleaned, TEAM_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return Result.failure(nameError);
        }
        if (findTeamByName(cleaned) != null) {
            return Result.failure(Error.DUPLICATE_NAME);
        }
        String actorUuid = getActingPlayerUuid();
        long now = System.currentTimeMillis();
        Team team = new Team();
        team.id = generateUniqueTeamId();
        team.name = cleaned;
        team.leaderUuid = actorUuid;
        team.memberUuids.add(actorUuid);
        team.createdAt = now;
        team.updatedAt = now;
        TEAMS.put(team.id, team);
        return Result.ok();
    }

    public static synchronized Result renameTeam(String teamId, String newName) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!team.leaderUuid.equals(actorUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        String cleaned = trimName(newName);
        Error nameError = validateName(cleaned, TEAM_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return Result.failure(nameError);
        }
        Team existing = findTeamByName(cleaned);
        if (existing != null && !existing.id.equals(team.id)) {
            return Result.failure(Error.DUPLICATE_NAME);
        }
        team.name = cleaned;
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result invitePlayerToTeam(String teamId, String nameOrUuid) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!team.leaderUuid.equals(actorUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        PlayerIdentity target = resolvePlayer(nameOrUuid);
        if (target == null) {
            return Result.failure(Error.PLAYER_NOT_FOUND);
        }
        return addTeamPlayerInvite(team, target, actorUuid);
    }

    public static synchronized BulkInviteResult invitePlayersToTeam(String teamId, List<String> playerNames) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return BulkInviteResult.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!team.leaderUuid.equals(actorUuid)) {
            return BulkInviteResult.failure(Error.FORBIDDEN);
        }
        List<String> inputs = cleanInviteInputs(playerNames);
        if (inputs.isEmpty()) {
            return BulkInviteResult.ok(0, 0);
        }
        int invited = 0;
        int skipped = 0;
        for (String input : inputs) {
            PlayerIdentity target = resolvePlayer(input);
            if (target == null || !addTeamPlayerInvite(team, target, actorUuid).success()) {
                skipped++;
            } else {
                invited++;
            }
        }
        return BulkInviteResult.ok(invited, skipped);
    }

    private static Result addTeamPlayerInvite(Team team, PlayerIdentity target, String actorUuid) {
        if (team.memberUuids.contains(target.uuid())) {
            return Result.failure(Error.ALREADY_MEMBER);
        }
        for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
            if (invite.playerUuid.equals(target.uuid())) {
                return Result.failure(Error.ALREADY_INVITED);
            }
        }
        TeamPlayerInvite invite = new TeamPlayerInvite();
        invite.playerUuid = target.uuid();
        invite.invitedByUuid = actorUuid;
        invite.invitedAt = System.currentTimeMillis();
        team.pendingPlayerInvites.add(invite);
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result cancelTeamInvite(String teamId, String playerUuid) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String normalized = normalizeUuid(playerUuid);
        if (normalized == null) {
            return Result.failure(Error.INVALID_INPUT);
        }
        boolean removed = team.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(normalized));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result acceptTeamInvite(String teamId) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (team.memberUuids.contains(actorUuid)) {
            team.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
            return Result.failure(Error.ALREADY_MEMBER);
        }
        boolean removed = team.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        team.memberUuids.add(actorUuid);
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result denyTeamInvite(String teamId) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        boolean removed = team.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result kickTeamMember(String teamId, String playerUuid) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String normalized = normalizeUuid(playerUuid);
        if (normalized == null) {
            return Result.failure(Error.INVALID_INPUT);
        }
        if (normalized.equals(team.leaderUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!team.memberUuids.remove(normalized)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result leaveTeam(String teamId) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (team.leaderUuid.equals(actorUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!team.memberUuids.remove(actorUuid)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result transferTeamLeadership(String teamId, String newLeaderUuid) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String normalized = normalizeUuid(newLeaderUuid);
        if (normalized == null) {
            return Result.failure(Error.INVALID_INPUT);
        }
        if (!team.memberUuids.contains(normalized)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        if (normalized.equals(team.leaderUuid)) {
            return Result.failure(Error.INVALID_INPUT);
        }
        team.leaderUuid = normalized;
        team.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result disbandTeam(String teamId) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        TEAMS.remove(team.id);
        long now = System.currentTimeMillis();
        for (Alliance alliance : ALLIANCES.values()) {
            boolean changed = alliance.memberTeamIds.removeIf(id -> Objects.equals(id, team.id));
            changed |= alliance.pendingTeamInvites.removeIf(invite -> Objects.equals(invite.teamId, team.id));
            if (changed) {
                alliance.updatedAt = now;
            }
        }
        return Result.ok();
    }

    public static synchronized boolean isTeamLeader(String teamId, String playerUuid) {
        Team team = findTeamById(teamId);
        String normalized = normalizeUuid(playerUuid);
        return team != null && normalized != null && team.leaderUuid.equals(normalized);
    }

    public static synchronized boolean isTeamMember(String teamId, String playerUuid) {
        Team team = findTeamById(teamId);
        String normalized = normalizeUuid(playerUuid);
        return team != null && normalized != null && team.memberUuids.contains(normalized);
    }

    public static synchronized int teamMemberCount(String teamId) {
        Team team = findTeamById(teamId);
        if (team == null) {
            return 0;
        }
        Set<String> uuids = new HashSet<>(team.memberUuids);
        for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
            uuids.add(invite.playerUuid);
        }
        return uuids.size();
    }

    public static synchronized TeamPlayerInvite findTeamPlayerInvite(String teamId, String playerUuid) {
        Team team = findTeamById(teamId);
        String normalized = normalizeUuid(playerUuid);
        if (team == null || normalized == null) {
            return null;
        }
        for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
            if (invite.playerUuid.equals(normalized)) {
                return invite;
            }
        }
        return null;
    }

    public static synchronized List<Team> listTeamsInvitingPlayer(String playerUuid) {
        String normalized = normalizeUuid(playerUuid);
        ArrayList<Team> out = new ArrayList<>();
        if (normalized == null) {
            return out;
        }
        for (Team team : listTeams()) {
            for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
                if (invite.playerUuid.equals(normalized)) {
                    out.add(team);
                    break;
                }
            }
        }
        return out;
    }

    public static synchronized List<Team> listTeamsLedBy(String playerUuid) {
        String normalized = normalizeUuid(playerUuid);
        ArrayList<Team> out = new ArrayList<>();
        if (normalized == null) {
            return out;
        }
        for (Team team : listTeams()) {
            if (team.leaderUuid.equals(normalized)) {
                out.add(team);
            }
        }
        return out;
    }

    public static synchronized List<Team> listTeamsForPlayer(String playerUuid) {
        String normalized = normalizeUuid(playerUuid);
        ArrayList<Team> out = new ArrayList<>();
        if (normalized == null) {
            return out;
        }
        for (Team team : listTeams()) {
            if (team.memberUuids.contains(normalized)) {
                out.add(team);
            }
        }
        return out;
    }

    public static synchronized List<Alliance> listAlliances() {
        ArrayList<Alliance> out = new ArrayList<>(ALLIANCES.values());
        out.sort(Comparator.comparing((Alliance a) -> a.name.toLowerCase(Locale.ROOT))
                .thenComparing(a -> a.id));
        return out;
    }

    public static synchronized Alliance findAllianceById(String allianceId) {
        if (allianceId == null || allianceId.isBlank()) {
            return null;
        }
        return ALLIANCES.get(allianceId);
    }

    public static synchronized Alliance findAllianceByName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String needle = name.trim();
        for (Alliance alliance : ALLIANCES.values()) {
            if (alliance.name.equalsIgnoreCase(needle)) {
                return alliance;
            }
        }
        return null;
    }

    public static synchronized Result createAlliance(String name) {
        return createAlliance(name, "", randomAllianceColor());
    }

    public static synchronized Result createAlliance(String name, String description, int color) {
        ensureActingPlayerInitialized();
        String cleanedName = trimName(name);
        Error nameError = validateName(cleanedName, ALLIANCE_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return Result.failure(nameError);
        }
        Error descriptionError = validateDescription(description);
        if (descriptionError != Error.NONE) {
            return Result.failure(descriptionError);
        }
        if (!isValidColor(color)) {
            return Result.failure(Error.INVALID_COLOR);
        }
        if (findAllianceByName(cleanedName) != null) {
            return Result.failure(Error.DUPLICATE_NAME);
        }
        String actorUuid = getActingPlayerUuid();
        long now = System.currentTimeMillis();
        Alliance alliance = new Alliance();
        alliance.id = generateUniqueAllianceId();
        alliance.name = cleanedName;
        alliance.description = description == null ? "" : description.trim();
        alliance.color = color;
        alliance.ownerUuid = actorUuid;
        alliance.individualMemberUuids.add(actorUuid);
        alliance.createdAt = now;
        alliance.updatedAt = now;
        ALLIANCES.put(alliance.id, alliance);
        return Result.ok();
    }

    public static synchronized Result updateAllianceInfo(String allianceId, String name, String description, int color) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String cleanedName = trimName(name);
        Error nameError = validateName(cleanedName, ALLIANCE_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return Result.failure(nameError);
        }
        Error descriptionError = validateDescription(description);
        if (descriptionError != Error.NONE) {
            return Result.failure(descriptionError);
        }
        if (!isValidColor(color)) {
            return Result.failure(Error.INVALID_COLOR);
        }
        Alliance existing = findAllianceByName(cleanedName);
        if (existing != null && !existing.id.equals(alliance.id)) {
            return Result.failure(Error.DUPLICATE_NAME);
        }
        alliance.name = cleanedName;
        alliance.description = description == null ? "" : description.trim();
        alliance.color = color;
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result inviteTeamToAlliance(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!alliance.ownerUuid.equals(actorUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        Team team = findTeamById(teamId == null ? null : teamId.trim());
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (alliance.memberTeamIds.contains(team.id)) {
            return Result.failure(Error.ALREADY_MEMBER);
        }
        for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
            if (invite.teamId.equals(team.id)) {
                return Result.failure(Error.ALREADY_INVITED);
            }
        }
        AllianceTeamInvite invite = new AllianceTeamInvite();
        invite.teamId = team.id;
        invite.invitedByUuid = actorUuid;
        invite.invitedAt = System.currentTimeMillis();
        alliance.pendingTeamInvites.add(invite);
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result cancelAllianceTeamInvite(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        boolean removed = alliance.pendingTeamInvites.removeIf(invite -> Objects.equals(invite.teamId, teamId));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result acceptAllianceTeamInvite(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (alliance.memberTeamIds.contains(team.id)) {
            return Result.failure(Error.ALREADY_MEMBER);
        }
        boolean removed = alliance.pendingTeamInvites.removeIf(invite -> invite.teamId.equals(team.id));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.memberTeamIds.add(team.id);
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result denyAllianceTeamInvite(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        boolean removed = alliance.pendingTeamInvites.removeIf(invite -> Objects.equals(invite.teamId, team.id));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result leaveAllianceAsTeam(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        Team team = findTeamById(teamId);
        if (team == null) {
            return Result.failure(Error.TEAM_NOT_FOUND);
        }
        if (!team.leaderUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!alliance.memberTeamIds.remove(team.id)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result removeTeamFromAlliance(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!alliance.memberTeamIds.removeIf(id -> Objects.equals(id, teamId))) {
            return Result.failure(Error.NOT_MEMBER);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result invitePlayerToAlliance(String allianceId, String nameOrUuid) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!alliance.ownerUuid.equals(actorUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        PlayerIdentity target = resolvePlayer(nameOrUuid);
        if (target == null) {
            return Result.failure(Error.PLAYER_NOT_FOUND);
        }
        return addAlliancePlayerInvite(alliance, target, actorUuid);
    }

    public static synchronized BulkInviteResult invitePlayersToAlliance(String allianceId, List<String> playerNames) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return BulkInviteResult.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (!alliance.ownerUuid.equals(actorUuid)) {
            return BulkInviteResult.failure(Error.FORBIDDEN);
        }
        List<String> inputs = cleanInviteInputs(playerNames);
        if (inputs.isEmpty()) {
            return BulkInviteResult.ok(0, 0);
        }
        int invited = 0;
        int skipped = 0;
        for (String input : inputs) {
            PlayerIdentity target = resolvePlayer(input);
            if (target == null || !addAlliancePlayerInvite(alliance, target, actorUuid).success()) {
                skipped++;
            } else {
                invited++;
            }
        }
        return BulkInviteResult.ok(invited, skipped);
    }

    private static Result addAlliancePlayerInvite(Alliance alliance, PlayerIdentity target, String actorUuid) {
        if (alliance.individualMemberUuids.contains(target.uuid())) {
            return Result.failure(Error.ALREADY_MEMBER);
        }
        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            if (invite.playerUuid.equals(target.uuid())) {
                return Result.failure(Error.ALREADY_INVITED);
            }
        }
        AlliancePlayerInvite invite = new AlliancePlayerInvite();
        invite.playerUuid = target.uuid();
        invite.invitedByUuid = actorUuid;
        invite.invitedAt = System.currentTimeMillis();
        alliance.pendingPlayerInvites.add(invite);
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result cancelAlliancePlayerInvite(String allianceId, String playerUuid) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String normalized = normalizeUuid(playerUuid);
        if (normalized == null) {
            return Result.failure(Error.INVALID_INPUT);
        }
        boolean removed = alliance.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(normalized));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result acceptAlliancePlayerInvite(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (alliance.individualMemberUuids.contains(actorUuid)) {
            alliance.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
            return Result.failure(Error.ALREADY_MEMBER);
        }
        boolean removed = alliance.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.individualMemberUuids.add(actorUuid);
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result denyAlliancePlayerInvite(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        boolean removed = alliance.pendingPlayerInvites.removeIf(invite -> invite.playerUuid.equals(actorUuid));
        if (!removed) {
            return Result.failure(Error.INVITE_NOT_FOUND);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result removeIndividualMember(String allianceId, String playerUuid) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        String normalized = normalizeUuid(playerUuid);
        if (normalized == null) {
            return Result.failure(Error.INVALID_INPUT);
        }
        if (normalized.equals(alliance.ownerUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!alliance.individualMemberUuids.remove(normalized)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result leaveAllianceAsPlayer(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        String actorUuid = getActingPlayerUuid();
        if (actorUuid.equals(alliance.ownerUuid)) {
            return Result.failure(Error.FORBIDDEN);
        }
        if (!alliance.individualMemberUuids.remove(actorUuid)) {
            return Result.failure(Error.NOT_MEMBER);
        }
        alliance.updatedAt = System.currentTimeMillis();
        return Result.ok();
    }

    public static synchronized Result deleteAlliance(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return Result.failure(Error.ALLIANCE_NOT_FOUND);
        }
        if (!alliance.ownerUuid.equals(getActingPlayerUuid())) {
            return Result.failure(Error.FORBIDDEN);
        }
        ALLIANCES.remove(alliance.id);
        return Result.ok();
    }

    public static synchronized boolean isAllianceOwner(String allianceId, String playerUuid) {
        Alliance alliance = findAllianceById(allianceId);
        String normalized = normalizeUuid(playerUuid);
        return alliance != null && normalized != null && alliance.ownerUuid.equals(normalized);
    }

    public static synchronized boolean isAllianceIndividualMember(String allianceId, String playerUuid) {
        Alliance alliance = findAllianceById(allianceId);
        String normalized = normalizeUuid(playerUuid);
        return alliance != null && normalized != null && alliance.individualMemberUuids.contains(normalized);
    }

    public static synchronized int allianceTeamCount(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        return alliance == null ? 0 : alliance.memberTeamIds.size();
    }

    public static synchronized int allianceIndividualMemberCount(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return 0;
        }
        Set<String> uuids = new HashSet<>(alliance.individualMemberUuids);
        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            uuids.add(invite.playerUuid);
        }
        return uuids.size();
    }

    public static synchronized int allianceUniquePlayerCount(String allianceId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null) {
            return 0;
        }
        Set<String> uuids = new HashSet<>(alliance.individualMemberUuids);
        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            uuids.add(invite.playerUuid);
        }
        for (String teamId : alliance.memberTeamIds) {
            Team team = TEAMS.get(teamId);
            if (team != null) {
                uuids.addAll(team.memberUuids);
                for (TeamPlayerInvite invite : team.pendingPlayerInvites) {
                    uuids.add(invite.playerUuid);
                }
            }
        }
        return uuids.size();
    }

    public static synchronized AllianceTeamInvite findAllianceTeamInvite(String allianceId, String teamId) {
        Alliance alliance = findAllianceById(allianceId);
        if (alliance == null || teamId == null) {
            return null;
        }
        for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
            if (invite.teamId.equals(teamId)) {
                return invite;
            }
        }
        return null;
    }

    public static synchronized AlliancePlayerInvite findAlliancePlayerInvite(String allianceId, String playerUuid) {
        Alliance alliance = findAllianceById(allianceId);
        String normalized = normalizeUuid(playerUuid);
        if (alliance == null || normalized == null) {
            return null;
        }
        for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
            if (invite.playerUuid.equals(normalized)) {
                return invite;
            }
        }
        return null;
    }

    public static synchronized List<Alliance> listAlliancesForTeam(String teamId) {
        ArrayList<Alliance> out = new ArrayList<>();
        if (teamId == null || teamId.isBlank()) {
            return out;
        }
        for (Alliance alliance : listAlliances()) {
            if (alliance.memberTeamIds.contains(teamId)) {
                out.add(alliance);
            }
        }
        return out;
    }

    public static synchronized List<Alliance> listAlliancesInvitingTeam(String teamId) {
        ArrayList<Alliance> out = new ArrayList<>();
        if (teamId == null || teamId.isBlank()) {
            return out;
        }
        for (Alliance alliance : listAlliances()) {
            for (AllianceTeamInvite invite : alliance.pendingTeamInvites) {
                if (invite.teamId.equals(teamId)) {
                    out.add(alliance);
                    break;
                }
            }
        }
        return out;
    }

    public static synchronized List<Alliance> listAlliancesInvitingPlayer(String playerUuid) {
        String normalized = normalizeUuid(playerUuid);
        ArrayList<Alliance> out = new ArrayList<>();
        if (normalized == null) {
            return out;
        }
        for (Alliance alliance : listAlliances()) {
            for (AlliancePlayerInvite invite : alliance.pendingPlayerInvites) {
                if (invite.playerUuid.equals(normalized)) {
                    out.add(alliance);
                    break;
                }
            }
        }
        return out;
    }

    public static synchronized List<Alliance> listAlliancesForPlayer(String playerUuid) {
        String normalized = normalizeUuid(playerUuid);
        ArrayList<Alliance> out = new ArrayList<>();
        if (normalized == null) {
            return out;
        }
        for (Alliance alliance : listAlliances()) {
            if (isPlayerInAlliance(alliance, normalized)) {
                out.add(alliance);
            }
        }
        return out;
    }

    private static boolean isPlayerInAlliance(Alliance alliance, String normalizedPlayerUuid) {
        if (alliance == null || normalizedPlayerUuid == null) {
            return false;
        }
        if (normalizedPlayerUuid.equals(alliance.ownerUuid)
                || alliance.individualMemberUuids.contains(normalizedPlayerUuid)) {
            return true;
        }
        for (String teamId : alliance.memberTeamIds) {
            Team team = TEAMS.get(teamId);
            if (team != null && team.memberUuids.contains(normalizedPlayerUuid)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> cleanInviteInputs(List<String> inputs) {
        ArrayList<String> cleaned = new ArrayList<>();
        if (inputs != null) {
            for (String input : inputs) {
                if (input == null || input.isBlank()) {
                    continue;
                }
                cleaned.add(input.trim());
            }
        }
        return cleaned;
    }


    private static String generateUniqueTeamId() {
        for (int attempt = 0; attempt < 1000; attempt++) {
            String candidate = randomId();
            if (!TEAMS.containsKey(candidate) && !ALLIANCES.containsKey(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Failed to generate unique team id");
    }

    private static String generateUniqueAllianceId() {
        for (int attempt = 0; attempt < 1000; attempt++) {
            String candidate = randomId();
            if (!ALLIANCES.containsKey(candidate) && !TEAMS.containsKey(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Failed to generate unique alliance id");
    }

    private static String randomId() {
        StringBuilder out = new StringBuilder(ID_LENGTH);
        for (int i = 0; i < ID_LENGTH; i++) {
            out.append(ID_ALPHABET.charAt(ID_RANDOM.nextInt(ID_ALPHABET.length())));
        }
        return out.toString();
    }

    public static synchronized Error validateTeamName(String name, String ignoreTeamId) {
        String cleaned = trimName(name);
        Error nameError = validateName(cleaned, TEAM_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return nameError;
        }
        Team existing = findTeamByName(cleaned);
        if (existing != null && !existing.id.equals(ignoreTeamId)) {
            return Error.DUPLICATE_NAME;
        }
        return Error.NONE;
    }

    public static synchronized Error validateAllianceName(String name, String ignoreAllianceId) {
        String cleaned = trimName(name);
        Error nameError = validateName(cleaned, ALLIANCE_NAME_MAX_LENGTH);
        if (nameError != Error.NONE) {
            return nameError;
        }
        Alliance existing = findAllianceByName(cleaned);
        if (existing != null && !existing.id.equals(ignoreAllianceId)) {
            return Error.DUPLICATE_NAME;
        }
        return Error.NONE;
    }

    public static Error validateAllianceDescription(String description) {
        return validateDescription(description);
    }

    public static boolean isValidPlayerInput(String input) {
        if (input == null) {
            return false;
        }
        String trimmed = input.trim();
        if (trimmed.isBlank()) {
            return false;
        }
        if (normalizeUuid(trimmed) != null) {
            return true;
        }
        return trimmed.length() <= PLAYER_NAME_MAX_LENGTH;
    }

    private static String trimName(String name) {
        return name == null ? "" : name.trim();
    }

    private static Error validateName(String cleanedName, int maxLength) {
        if (cleanedName == null || cleanedName.isBlank()) {
            return Error.INVALID_NAME;
        }
        if (cleanedName.length() > maxLength) {
            return Error.NAME_TOO_LONG;
        }
        return Error.NONE;
    }

    private static Error validateDescription(String description) {
        if (description != null && description.trim().length() > ALLIANCE_DESCRIPTION_MAX_LENGTH) {
            return Error.INVALID_DESCRIPTION;
        }
        return Error.NONE;
    }

    private static boolean isValidColor(int color) {
        return color >= 0 && color <= 0xFFFFFF;
    }

    /**
     * Picks a random color that stays bright enough to remain readable in the UI.
     */
    private static int randomAllianceColor() {
        int red = MIN_RANDOM_COLOR_CHANNEL + ID_RANDOM.nextInt(256 - MIN_RANDOM_COLOR_CHANNEL);
        int green = MIN_RANDOM_COLOR_CHANNEL + ID_RANDOM.nextInt(256 - MIN_RANDOM_COLOR_CHANNEL);
        int blue = MIN_RANDOM_COLOR_CHANNEL + ID_RANDOM.nextInt(256 - MIN_RANDOM_COLOR_CHANNEL);
        return (red << 16) | (green << 8) | blue;
    }

    private static String normalizeUuid(String uuidLike) {
        return AllianceProfileCacheManager.normalizeUuid(uuidLike);
    }
}
