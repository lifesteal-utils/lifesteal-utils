package dev.candycup.lifestealutils.features.alliances.v2;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class AllianceV2Models {
    public static final int DEFAULT_ALLIANCE_COLOR = 0x55FF55;
    public static final int TEAM_NAME_MAX_LENGTH = 32;
    public static final int ALLIANCE_NAME_MAX_LENGTH = 32;
    public static final int ALLIANCE_DESCRIPTION_MAX_LENGTH = 1024;
    public static final int PLAYER_NAME_MAX_LENGTH = 32;

    private AllianceV2Models() {
    }

    public enum Error {
        NONE, INVALID_NAME, NAME_TOO_LONG, INVALID_DESCRIPTION, INVALID_COLOR, PLAYER_NOT_FOUND,
        TEAM_NOT_FOUND, ALLIANCE_NOT_FOUND, FORBIDDEN, ALREADY_MEMBER, NOT_MEMBER, ALREADY_INVITED,
        INVITE_NOT_FOUND, INVALID_INPUT, NETWORK_ERROR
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
            return new BulkInviteResult(0, 0, error);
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

        public Team copy() {
            Team c = new Team();
            c.id = id;
            c.name = name;
            c.leaderUuid = leaderUuid;
            c.memberUuids = new ArrayList<>(memberUuids);
            for (TeamPlayerInvite invite : pendingPlayerInvites) {
                c.pendingPlayerInvites.add(invite.copy());
            }
            c.createdAt = createdAt;
            c.updatedAt = updatedAt;
            return c;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof Team t
                    && Objects.equals(id, t.id) && Objects.equals(name, t.name)
                    && Objects.equals(leaderUuid, t.leaderUuid)
                    && Objects.equals(memberUuids, t.memberUuids)
                    && Objects.equals(pendingPlayerInvites, t.pendingPlayerInvites)
                    && createdAt == t.createdAt && updatedAt == t.updatedAt;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(id);
        }
    }

    public static final class TeamPlayerInvite {
        public String playerUuid = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;

        public TeamPlayerInvite copy() {
            TeamPlayerInvite c = new TeamPlayerInvite();
            c.playerUuid = playerUuid;
            c.invitedByUuid = invitedByUuid;
            c.invitedAt = invitedAt;
            return c;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof TeamPlayerInvite i
                    && Objects.equals(playerUuid, i.playerUuid)
                    && Objects.equals(invitedByUuid, i.invitedByUuid) && invitedAt == i.invitedAt;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(playerUuid);
        }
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

        public Alliance copy() {
            Alliance c = new Alliance();
            c.id = id;
            c.name = name;
            c.description = description;
            c.color = color;
            c.ownerUuid = ownerUuid;
            c.memberTeamIds = new ArrayList<>(memberTeamIds);
            c.individualMemberUuids = new ArrayList<>(individualMemberUuids);
            for (AllianceTeamInvite invite : pendingTeamInvites) {
                c.pendingTeamInvites.add(invite.copy());
            }
            for (AlliancePlayerInvite invite : pendingPlayerInvites) {
                c.pendingPlayerInvites.add(invite.copy());
            }
            c.createdAt = createdAt;
            c.updatedAt = updatedAt;
            return c;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof Alliance a
                    && Objects.equals(id, a.id) && Objects.equals(name, a.name)
                    && Objects.equals(description, a.description) && color == a.color
                    && Objects.equals(ownerUuid, a.ownerUuid)
                    && Objects.equals(memberTeamIds, a.memberTeamIds)
                    && Objects.equals(individualMemberUuids, a.individualMemberUuids)
                    && Objects.equals(pendingTeamInvites, a.pendingTeamInvites)
                    && Objects.equals(pendingPlayerInvites, a.pendingPlayerInvites)
                    && createdAt == a.createdAt && updatedAt == a.updatedAt;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(id);
        }
    }

    public static final class AllianceTeamInvite {
        public String teamId = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;

        public AllianceTeamInvite copy() {
            AllianceTeamInvite c = new AllianceTeamInvite();
            c.teamId = teamId;
            c.invitedByUuid = invitedByUuid;
            c.invitedAt = invitedAt;
            return c;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof AllianceTeamInvite i
                    && Objects.equals(teamId, i.teamId)
                    && Objects.equals(invitedByUuid, i.invitedByUuid) && invitedAt == i.invitedAt;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(teamId);
        }
    }

    public static final class AlliancePlayerInvite {
        public String playerUuid = "";
        public String invitedByUuid = "";
        public long invitedAt = 0L;

        public AlliancePlayerInvite copy() {
            AlliancePlayerInvite c = new AlliancePlayerInvite();
            c.playerUuid = playerUuid;
            c.invitedByUuid = invitedByUuid;
            c.invitedAt = invitedAt;
            return c;
        }

        @Override
        public boolean equals(Object o) {
            return this == o || o instanceof AlliancePlayerInvite i
                    && Objects.equals(playerUuid, i.playerUuid)
                    && Objects.equals(invitedByUuid, i.invitedByUuid) && invitedAt == i.invitedAt;
        }

        @Override
        public int hashCode() {
            return Objects.hashCode(playerUuid);
        }
    }
}