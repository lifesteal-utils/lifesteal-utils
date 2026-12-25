package dev.candycup.lifestealutils.gaia.modules.alliancesv2;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Alliance;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AlliancePlayerInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.AllianceTeamInvite;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Error;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.Team;
import dev.candycup.lifestealutils.features.alliances.v2.AllianceV2Models.TeamPlayerInvite;
import dev.candycup.lifestealutils.gaia.GaiaApiClient;
import dev.candycup.lifestealutils.interapi.NetworkUtilsController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AlliancesV2Module {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifestealutils/alliances/v2");
    private static final Gson GSON = new GsonBuilder().create();
    private static final Duration API_TIMEOUT = Duration.ofSeconds(10);
    private static final String BASE_PATH = "/v2";

    private final GaiaApiClient apiClient;

    public AlliancesV2Module(GaiaApiClient apiClient) {
        this.apiClient = apiClient;
    }

    public ApiResult<List<Team>> listTeams() {
        NetworkUtilsController.HttpResult result = apiClient.getWithAuth(BASE_PATH + "/teams", API_TIMEOUT, 0);
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("teams") || !root.get("teams").isJsonArray()) {
            return invalidResponse("listTeams");
        }
        List<Team> teams = new ArrayList<>();
        for (JsonElement element : root.getAsJsonArray("teams")) {
            if (!element.isJsonObject()) {
                continue;
            }
            Team team = parseTeam(element.getAsJsonObject());
            if (team != null) {
                teams.add(team);
            }
        }
        return ApiResult.ok(teams);
    }

    public ApiResult<Team> getTeam(String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.getWithAuth(BASE_PATH + "/teams/" + teamId, API_TIMEOUT, 0);
        return parseTeamResponse(result, "getTeam");
    }

    public ApiResult<Team> createTeam(String name) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams", body.toString(), API_TIMEOUT, 0);
        return parseTeamResponse(result, "createTeam");
    }

    public ApiResult<Team> updateTeam(String teamId, String name) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        NetworkUtilsController.HttpResult result = apiClient.putJsonWithAuth(
                BASE_PATH + "/teams/" + teamId, body.toString(), API_TIMEOUT, 0);
        return parseTeamResponse(result, "updateTeam");
    }

    public ApiResult<Void> deleteTeam(String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/teams/" + teamId, API_TIMEOUT, 0);
        return parseEmptyResponse(result, "deleteTeam");
    }

    public ApiResult<Team> invitePlayerToTeam(String teamId, String player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", player);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/invites", body.toString(), API_TIMEOUT, 0);
        return parseTeamResponse(result, "invitePlayerToTeam");
    }

    public ApiResult<BulkResult<Team>> bulkInvitePlayersToTeam(String teamId, List<String> players) {
        JsonObject body = new JsonObject();
        body.add("players", toJsonArray(players));
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/invites/bulk", body.toString(), API_TIMEOUT, 0);
        return parseTeamBulkResponse(result, "bulkInvitePlayersToTeam");
    }

    public ApiResult<Team> cancelTeamInvite(String teamId, String playerUuid) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/teams/" + teamId + "/invites/" + playerUuid, API_TIMEOUT, 0);
        return parseTeamResponse(result, "cancelTeamInvite");
    }

    public ApiResult<Team> acceptTeamInvite(String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/invites/accept", "{}", API_TIMEOUT, 0);
        return parseTeamResponse(result, "acceptTeamInvite");
    }

    public ApiResult<Team> denyTeamInvite(String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/invites/deny", "{}", API_TIMEOUT, 0);
        return parseTeamResponse(result, "denyTeamInvite");
    }

    public ApiResult<Team> kickTeamMember(String teamId, String playerUuid) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/teams/" + teamId + "/members/" + playerUuid, API_TIMEOUT, 0);
        return parseTeamResponse(result, "kickTeamMember");
    }

    public ApiResult<Team> leaveTeam(String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/leave", "{}", API_TIMEOUT, 0);
        return parseTeamResponse(result, "leaveTeam");
    }

    public ApiResult<Team> transferTeamLeadership(String teamId, String playerUuid) {
        JsonObject body = new JsonObject();
        body.addProperty("playerUuid", playerUuid);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/teams/" + teamId + "/transfer", body.toString(), API_TIMEOUT, 0);
        return parseTeamResponse(result, "transferTeamLeadership");
    }

    public ApiResult<List<Alliance>> listAlliances() {
        NetworkUtilsController.HttpResult result = apiClient.getWithAuth(BASE_PATH + "/alliances", API_TIMEOUT, 0);
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("alliances") || !root.get("alliances").isJsonArray()) {
            return invalidResponse("listAlliances");
        }
        List<Alliance> alliances = new ArrayList<>();
        for (JsonElement element : root.getAsJsonArray("alliances")) {
            if (!element.isJsonObject()) {
                continue;
            }
            Alliance alliance = parseAlliance(element.getAsJsonObject());
            if (alliance != null) {
                alliances.add(alliance);
            }
        }
        return ApiResult.ok(alliances);
    }

    public ApiResult<Alliance> getAlliance(String allianceId) {
        NetworkUtilsController.HttpResult result = apiClient.getWithAuth(
                BASE_PATH + "/alliances/" + allianceId, API_TIMEOUT, 0);
        return parseAllianceResponse(result, "getAlliance");
    }

    public ApiResult<Alliance> createAlliance(String name, String description, int color) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.addProperty("description", description == null ? "" : description);
        body.addProperty("color", color);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances", body.toString(), API_TIMEOUT, 0);
        return parseAllianceResponse(result, "createAlliance");
    }

    public ApiResult<Alliance> updateAlliance(String allianceId, String name, String description, int color) {
        JsonObject body = new JsonObject();
        body.addProperty("name", name);
        body.addProperty("description", description == null ? "" : description);
        body.addProperty("color", color);
        NetworkUtilsController.HttpResult result = apiClient.putJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId, body.toString(), API_TIMEOUT, 0);
        return parseAllianceResponse(result, "updateAlliance");
    }

    public ApiResult<Void> deleteAlliance(String allianceId) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/alliances/" + allianceId, API_TIMEOUT, 0);
        return parseEmptyResponse(result, "deleteAlliance");
    }

    public ApiResult<Alliance> inviteTeamToAlliance(String allianceId, String teamId) {
        JsonObject body = new JsonObject();
        body.addProperty("teamId", teamId);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/team-invites", body.toString(), API_TIMEOUT, 0);
        return parseAllianceResponse(result, "inviteTeamToAlliance");
    }

    public ApiResult<Alliance> cancelAllianceTeamInvite(String allianceId, String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/team-invites/" + teamId, API_TIMEOUT, 0);
        return parseAllianceResponse(result, "cancelAllianceTeamInvite");
    }

    public ApiResult<Alliance> acceptAllianceTeamInvite(String allianceId, String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/team-invites/" + teamId + "/accept", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "acceptAllianceTeamInvite");
    }

    public ApiResult<Alliance> denyAllianceTeamInvite(String allianceId, String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/team-invites/" + teamId + "/deny", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "denyAllianceTeamInvite");
    }

    public ApiResult<Alliance> removeTeamFromAlliance(String allianceId, String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/teams/" + teamId, API_TIMEOUT, 0);
        return parseAllianceResponse(result, "removeTeamFromAlliance");
    }

    public ApiResult<Alliance> leaveAllianceAsTeam(String allianceId, String teamId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/teams/" + teamId + "/leave", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "leaveAllianceAsTeam");
    }

    public ApiResult<Alliance> invitePlayerToAlliance(String allianceId, String player) {
        JsonObject body = new JsonObject();
        body.addProperty("player", player);
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/player-invites", body.toString(), API_TIMEOUT, 0);
        return parseAllianceResponse(result, "invitePlayerToAlliance");
    }

    public ApiResult<BulkResult<Alliance>> bulkInvitePlayersToAlliance(String allianceId, List<String> players) {
        JsonObject body = new JsonObject();
        body.add("players", toJsonArray(players));
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/player-invites/bulk", body.toString(), API_TIMEOUT, 0);
        return parseAllianceBulkResponse(result, "bulkInvitePlayersToAlliance");
    }

    public ApiResult<Alliance> cancelAlliancePlayerInvite(String allianceId, String playerUuid) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/player-invites/" + playerUuid, API_TIMEOUT, 0);
        return parseAllianceResponse(result, "cancelAlliancePlayerInvite");
    }

    public ApiResult<Alliance> acceptAlliancePlayerInvite(String allianceId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/player-invites/accept", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "acceptAlliancePlayerInvite");
    }

    public ApiResult<Alliance> denyAlliancePlayerInvite(String allianceId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/player-invites/deny", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "denyAlliancePlayerInvite");
    }

    public ApiResult<Alliance> removeIndividualMember(String allianceId, String playerUuid) {
        NetworkUtilsController.HttpResult result = apiClient.deleteWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/members/" + playerUuid, API_TIMEOUT, 0);
        return parseAllianceResponse(result, "removeIndividualMember");
    }

    public ApiResult<Alliance> leaveAllianceAsPlayer(String allianceId) {
        NetworkUtilsController.HttpResult result = apiClient.postJsonWithAuth(
                BASE_PATH + "/alliances/" + allianceId + "/leave", "{}", API_TIMEOUT, 0);
        return parseAllianceResponse(result, "leaveAllianceAsPlayer");
    }

    private ApiResult<Team> parseTeamResponse(NetworkUtilsController.HttpResult result, String operation) {
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("team") || !root.get("team").isJsonObject()) {
            return invalidResponse(operation);
        }
        Team team = parseTeam(root.getAsJsonObject("team"));
        if (team == null) {
            return invalidResponse(operation);
        }
        return ApiResult.ok(team);
    }

    private ApiResult<Alliance> parseAllianceResponse(NetworkUtilsController.HttpResult result, String operation) {
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("alliance") || !root.get("alliance").isJsonObject()) {
            return invalidResponse(operation);
        }
        Alliance alliance = parseAlliance(root.getAsJsonObject("alliance"));
        if (alliance == null) {
            return invalidResponse(operation);
        }
        return ApiResult.ok(alliance);
    }

    private ApiResult<Void> parseEmptyResponse(NetworkUtilsController.HttpResult result, String operation) {
        if (!result.success()) {
            return httpFailure(result);
        }
        return ApiResult.ok(null);
    }

    private ApiResult<BulkResult<Team>> parseTeamBulkResponse(NetworkUtilsController.HttpResult result, String operation) {
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("team") || !root.get("team").isJsonObject()) {
            return invalidResponse(operation);
        }
        Team team = parseTeam(root.getAsJsonObject("team"));
        if (team == null) {
            return invalidResponse(operation);
        }
        return ApiResult.ok(new BulkResult<>(
                getInt(root, "invited", 0),
                getInt(root, "skipped", 0),
                parseInvitedPlayers(root),
                team
        ));
    }

    private ApiResult<BulkResult<Alliance>> parseAllianceBulkResponse(NetworkUtilsController.HttpResult result, String operation) {
        if (!result.success()) {
            return httpFailure(result);
        }
        JsonObject root = parseObject(result.body());
        if (root == null || !root.has("alliance") || !root.get("alliance").isJsonObject()) {
            return invalidResponse(operation);
        }
        Alliance alliance = parseAlliance(root.getAsJsonObject("alliance"));
        if (alliance == null) {
            return invalidResponse(operation);
        }
        return ApiResult.ok(new BulkResult<>(
                getInt(root, "invited", 0),
                getInt(root, "skipped", 0),
                parseInvitedPlayers(root),
                alliance
        ));
    }

    private static List<InvitedPlayer> parseInvitedPlayers(JsonObject root) {
        List<InvitedPlayer> out = new ArrayList<>();
        if (root == null || !root.has("invitedPlayers") || !root.get("invitedPlayers").isJsonArray()) {
            return out;
        }
        for (JsonElement element : root.getAsJsonArray("invitedPlayers")) {
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject invitedObject = element.getAsJsonObject();
            String playerUuid = getString(invitedObject, "playerUuid");
            if (playerUuid.isBlank()) {
                continue;
            }
            out.add(new InvitedPlayer(playerUuid, getString(invitedObject, "name")));
        }
        return out;
    }

    private static JsonArray toJsonArray(List<String> values) {
        JsonArray array = new JsonArray();
        if (values != null) {
            for (String value : values) {
                array.add(value);
            }
        }
        return array;
    }

    private static Team parseTeam(JsonObject object) {
        if (object == null) {
            return null;
        }
        Team team = new Team();
        team.id = getString(object, "id");
        team.name = getString(object, "name");
        team.leaderUuid = getString(object, "leaderUuid");
        team.memberUuids = getStringList(object, "memberUuids");
        team.pendingPlayerInvites = new ArrayList<>();
        if (object.has("pendingPlayerInvites") && object.get("pendingPlayerInvites").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("pendingPlayerInvites")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject inviteObject = element.getAsJsonObject();
                TeamPlayerInvite invite = new TeamPlayerInvite();
                invite.playerUuid = getString(inviteObject, "playerUuid");
                invite.invitedByUuid = getString(inviteObject, "invitedByUuid");
                invite.invitedAt = getLong(inviteObject, "invitedAt", 0L);
                team.pendingPlayerInvites.add(invite);
            }
        }
        team.createdAt = getLong(object, "createdAt", 0L);
        team.updatedAt = getLong(object, "updatedAt", 0L);
        return team;
    }

    private static Alliance parseAlliance(JsonObject object) {
        if (object == null) {
            return null;
        }
        Alliance alliance = new Alliance();
        alliance.id = getString(object, "id");
        alliance.name = getString(object, "name");
        alliance.description = getString(object, "description");
        alliance.color = getInt(object, "color", AllianceV2Models.DEFAULT_ALLIANCE_COLOR);
        alliance.ownerUuid = getString(object, "ownerUuid");
        alliance.memberTeamIds = getStringList(object, "memberTeamIds");
        alliance.individualMemberUuids = getStringList(object, "individualMemberUuids");
        alliance.pendingTeamInvites = new ArrayList<>();
        if (object.has("pendingTeamInvites") && object.get("pendingTeamInvites").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("pendingTeamInvites")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject inviteObject = element.getAsJsonObject();
                AllianceTeamInvite invite = new AllianceTeamInvite();
                invite.teamId = getString(inviteObject, "teamId");
                invite.invitedByUuid = getString(inviteObject, "invitedByUuid");
                invite.invitedAt = getLong(inviteObject, "invitedAt", 0L);
                alliance.pendingTeamInvites.add(invite);
            }
        }
        alliance.pendingPlayerInvites = new ArrayList<>();
        if (object.has("pendingPlayerInvites") && object.get("pendingPlayerInvites").isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray("pendingPlayerInvites")) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject inviteObject = element.getAsJsonObject();
                AlliancePlayerInvite invite = new AlliancePlayerInvite();
                invite.playerUuid = getString(inviteObject, "playerUuid");
                invite.invitedByUuid = getString(inviteObject, "invitedByUuid");
                invite.invitedAt = getLong(inviteObject, "invitedAt", 0L);
                alliance.pendingPlayerInvites.add(invite);
            }
        }
        alliance.createdAt = getLong(object, "createdAt", 0L);
        alliance.updatedAt = getLong(object, "updatedAt", 0L);
        return alliance;
    }

    private static List<String> getStringList(JsonObject object, String key) {
        List<String> out = new ArrayList<>();
        if (object == null || !object.has(key) || !object.get(key).isJsonArray()) {
            return out;
        }
        for (JsonElement element : object.getAsJsonArray(key)) {
            if (element != null && element.isJsonPrimitive()) {
                try {
                    out.add(element.getAsString());
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    private static String getString(JsonObject object, String key) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return "";
        }
        try {
            return object.get(key).getAsString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static int getInt(JsonObject object, String key, int fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return object.get(key).getAsInt();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static long getLong(JsonObject object, String key, long fallback) {
        if (object == null || !object.has(key) || object.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return object.get(key).getAsLong();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static JsonObject parseObject(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        try {
            JsonElement element = JsonParser.parseString(source);
            if (element != null && element.isJsonObject()) {
                return element.getAsJsonObject();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static <T> ApiResult<T> httpFailure(NetworkUtilsController.HttpResult result) {
        String message = resolveErrorMessage(result);
        Error error = mapError(result.statusCode(), message);
        LOGGER.warn("Alliances v2 request failed ({}): {}", result.statusCode(), message);
        return ApiResult.failure(error, message);
    }

    private static <T> ApiResult<T> invalidResponse(String operation) {
        LOGGER.warn("Alliances v2 {} returned an invalid response", operation);
        return ApiResult.failure(Error.NETWORK_ERROR, "Invalid response from server");
    }

    static String resolveErrorMessage(NetworkUtilsController.HttpResult result) {
        String source = result.body();
        if (source == null || source.isBlank()) {
            source = result.error();
        }
        if (source == null || source.isBlank()) {
            return "unknown error";
        }
        try {
            JsonElement element = JsonParser.parseString(source);
            if (element.isJsonObject()) {
                JsonObject object = element.getAsJsonObject();
                if (object.has("error") && !object.get("error").isJsonNull()) {
                    JsonElement error = object.get("error");
                    if (error.isJsonPrimitive()) {
                        return error.getAsString();
                    }
                    if (error.isJsonObject()) {
                        JsonObject errorObject = error.getAsJsonObject();
                        if (errorObject.has("message") && !errorObject.get("message").isJsonNull()) {
                            return errorObject.get("message").getAsString();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // fall through to raw source
        }
        return source;
    }

    static Error mapError(int statusCode, String message) {
        String lower = message == null ? "" : message.toLowerCase(Locale.ROOT);
        if (lower.contains("name is required")) {
            return Error.INVALID_NAME;
        }
        if (lower.contains("name must be")) {
            return Error.NAME_TOO_LONG;
        }
        if (lower.contains("description must be")) {
            return Error.INVALID_DESCRIPTION;
        }
        if (lower.contains("color must be")) {
            return Error.INVALID_COLOR;
        }
        if (lower.contains("team not found")) {
            return Error.TEAM_NOT_FOUND;
        }
        if (lower.contains("alliance not found")) {
            return Error.ALLIANCE_NOT_FOUND;
        }
        if (lower.contains("player not found")) {
            return Error.PLAYER_NOT_FOUND;
        }
        if (lower.contains("invite not found")) {
            return Error.INVITE_NOT_FOUND;
        }
        if (lower.contains("already a member") || lower.contains("already an individual member")) {
            return Error.ALREADY_MEMBER;
        }
        if (lower.contains("already been invited")) {
            return Error.ALREADY_INVITED;
        }
        if (lower.contains("not a member")) {
            return Error.NOT_MEMBER;
        }
        if (lower.contains("permission")
                || lower.contains("only the ")
                || lower.contains("cannot leave")
                || lower.contains("cannot be removed")) {
            return Error.FORBIDDEN;
        }
        return switch (statusCode) {
            case 400 -> Error.INVALID_INPUT;
            case 401, 403 -> Error.FORBIDDEN;
            case -1, 500, 502, 503, 504 -> Error.NETWORK_ERROR;
            default -> Error.NETWORK_ERROR;
        };
    }

    public record ApiResult<T>(boolean success, T value, Error error, String message) {
        public static <T> ApiResult<T> ok(T value) {
            return new ApiResult<>(true, value, Error.NONE, null);
        }

        public static <T> ApiResult<T> failure(Error error, String message) {
            return new ApiResult<>(false, null, error == null ? Error.INVALID_INPUT : error, message);
        }
    }

    public record InvitedPlayer(String playerUuid, String name) {
        public InvitedPlayer {
            playerUuid = playerUuid == null ? "" : playerUuid;
            name = name == null ? "" : name;
        }
    }

    public record BulkResult<T>(int invited, int skipped, List<InvitedPlayer> invitedPlayers, T entity) {
        public BulkResult {
            invitedPlayers = invitedPlayers == null ? List.of() : invitedPlayers;
        }

        public BulkResult(int invited, int skipped, T entity) {
            this(invited, skipped, List.of(), entity);
        }
    }
}
