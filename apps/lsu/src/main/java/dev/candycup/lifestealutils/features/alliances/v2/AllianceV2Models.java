package dev.candycup.lifestealutils.features.alliances.v2;

import java.util.ArrayList;
import java.util.List;

public final class AllianceV2Models {
    public static final int DEFAULT_ALLIANCE_COLOR = 0x55FF55;
    public static final int TEAM_NAME_MAX_LENGTH = 32;
    public static final int ALLIANCE_NAME_MAX_LENGTH = 32;
    public static final int ALLIANCE_DESCRIPTION_MAX_LENGTH = 1024;
    public static final int PLAYER_NAME_MAX_LENGTH = 32;

    private AllianceV2Models() {
    }

    public enum Error {
        NONE,
        INVALID_NAME,
        NAME_TOO_LONG,
        DUPLICATE_NAME,
        INVALID_DESCRIPTION,
        INVALID_COLOR,
        PLAYER_NOT_FOUND,
        TEAM_NOT_FOUND,
        ALLIANCE_NOT_FOUND,
        FORBIDDEN,
        ALREADY_MEMBER,
        NOT_MEMBER,
        ALREADY_INVITED,
        INVITE_NOT_FOUND,
        INVALID_INPUT
    }

    public record Result(boolean success, Error error) {
        public static Result ok() {
            return new Result(true, Error.NONE);
        }

        public static Result failure(Error error) {
            return new Result(false, error == null ? Error.INVALID_INPUT : error);
        }
    }

    public record BulkInviteResult(int invited, int skipped, Error error) {
        public BulkInviteResult {
            error = error == null ? Error.INVALID_INPUT : error;
        }

        public boolean success() {
            return error == Error.NONE;
        }

        public static BulkInviteResult ok(int invited, int skipped) {
            return new BulkInviteResult(invited, skipped, Error.NONE);
        }

        public static BulkInviteResult failure(Error error) {
            return new BulkInviteResult(0, 0, error == null ? Error.INVALID_INPUT : error);
        }
    }

    public record PlayerIdentity(String uuid, String name) {
        public PlayerIdentity {
            uuid = uuid == null ? "" : uuid;
            name = name == null ? "" : name;
        }
    }

    public static final class Team {
        public String id = "";
        public String name = "";
        public String leaderUuid = "";
        public List<String> memberUuids = new ArrayList<>();
        public List<TeamPlayerInvite> pendingPlayerInvites = new ArrayList<>();
        public long createdAt = 0L;
        public long updatedAt = 0L;
    }

    public static final class TeamPlayerInvite {
        public String playerUuid = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;
    }

    public static final class Alliance {
        public String id = "";
        public String name = "";
        public String description = "";
        public int color = DEFAULT_ALLIANCE_COLOR;
        public String ownerUuid = "";
        public List<String> memberTeamIds = new ArrayList<>();
        public List<String> individualMemberUuids = new ArrayList<>();
        public List<AllianceTeamInvite> pendingTeamInvites = new ArrayList<>();
        public List<AlliancePlayerInvite> pendingPlayerInvites = new ArrayList<>();
        public long createdAt = 0L;
        public long updatedAt = 0L;
    }

    public static final class AllianceTeamInvite {
        public String teamId = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;
    }

    public static final class AlliancePlayerInvite {
        public String playerUuid = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;
    }
}
