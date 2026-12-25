import { t, type TSchema } from 'elysia'
import { ID_LENGTH, type Alliance, type Team } from './data.ts'

const MAX_NAME = 32
const MAX_DESCRIPTION = 1024
const MAX_BULK_INVITES = 100

const id = t.String({ minLength: ID_LENGTH, maxLength: ID_LENGTH, pattern: '^[A-Za-z0-9]{3}$' })
const name = t.String({ minLength: 1, maxLength: MAX_NAME })
const description = t.Optional(t.String({ maxLength: MAX_DESCRIPTION }))
const color = t.Optional(t.Number({ minimum: 0, maximum: 0xffffff, multipleOf: 1 }))
const shortText = t.Optional(t.String({ maxLength: 64 }))
const list = t.Optional(t.Array(t.String({ maxLength: 64 }), { maxItems: MAX_BULK_INVITES }))

export const idParams = t.Object({ id })
export const teamIdParams = t.Object({ id, teamId: id })
export const playerParams = t.Object({ id, playerUuid: t.String({ minLength: 32, maxLength: 36 }) })

export const teamBody = t.Object({ name })
export const createAllianceBody = t.Object({ name, description, color })
export const updateAllianceBody = t.Object({ name: t.Optional(name), description, color })
export const playerBody = t.Object({
    player: shortText, playerUuid: shortText, playerName: shortText,
    name: shortText, username: shortText, newLeaderUuid: shortText
})
export const bulkBody = t.Object({ players: list, playerNames: list, usernames: list })
export const inviteTeamBody = t.Object({ teamId: t.String({ minLength: 1, maxLength: 32 }) })

const playerInvite = t.Object({ playerUuid: t.String(), invitedByUuid: t.String(), invitedAt: t.Number() })
const teamInvite = t.Object({ teamId: t.String(), invitedByUuid: t.String(), invitedAt: t.Number() })

const team = t.Object({
    id: t.String(), name: t.String(), leaderUuid: t.String(),
    memberUuids: t.Array(t.String()),
    pendingPlayerInvites: t.Array(playerInvite),
    createdAt: t.Number(), updatedAt: t.Number()
})

const alliance = t.Object({
    id: t.String(), name: t.String(), description: t.String(), color: t.Number(), ownerUuid: t.String(),
    memberTeamIds: t.Array(t.String()),
    individualMemberUuids: t.Array(t.String()),
    pendingTeamInvites: t.Array(teamInvite),
    pendingPlayerInvites: t.Array(playerInvite),
    createdAt: t.Number(), updatedAt: t.Number()
})

const success = t.Literal(true)
const bulk = {
    invited: t.Number(),
    skipped: t.Number(),
    invitedPlayers: t.Array(t.Object({ playerUuid: t.String(), name: t.String() }))
}

export const teamResult = t.Object({ success, team })
export const teamList = t.Object({ success, teams: t.Array(team) })
export const teamBulkResult = t.Object({ success, ...bulk, team })
export const allianceResult = t.Object({ success, alliance })
export const allianceList = t.Object({ success, alliances: t.Array(alliance) })
export const allianceBulkResult = t.Object({ success, ...bulk, alliance })

const error = t.Object({ success: t.Literal(false), error: t.String() })
export const errors = { 400: error, 401: error, 403: error, 404: error, 409: error, 503: error }
export const ok = <S extends TSchema>(schema: S) => ({ 200: schema, ...errors })
export const created = <S extends TSchema>(schema: S) => ({ 201: schema, ...errors })
export const noContent = { 204: t.Void(), ...errors }

const toPlayerInvite = (invite: { playerUuid: string; invitedByUuid: string; invitedAt: Date }) => ({
    playerUuid: invite.playerUuid,
    invitedByUuid: invite.invitedByUuid,
    invitedAt: invite.invitedAt.getTime()
})

export const toTeam = (value: Team) => ({
    id: value.id,
    name: value.name,
    leaderUuid: value.leaderUuid,
    memberUuids: value.members.map((member) => member.playerUuid),
    pendingPlayerInvites: value.playerInvites.map(toPlayerInvite),
    createdAt: value.createdAt.getTime(),
    updatedAt: value.updatedAt.getTime()
})

export const toAlliance = (value: Alliance) => ({
    id: value.id,
    name: value.name,
    description: value.description,
    color: value.color,
    ownerUuid: value.ownerUuid,
    memberTeamIds: value.teams.map((entry) => entry.teamId),
    individualMemberUuids: value.members.map((member) => member.playerUuid),
    pendingTeamInvites: value.teamInvites.map((invite) => ({
        teamId: invite.teamId,
        invitedByUuid: invite.invitedByUuid,
        invitedAt: invite.invitedAt.getTime()
    })),
    pendingPlayerInvites: value.playerInvites.map(toPlayerInvite),
    createdAt: value.createdAt.getTime(),
    updatedAt: value.updatedAt.getTime()
})

export const teamResponse = (value: Team) => ({ success: true as const, team: toTeam(value) })
export const allianceResponse = (value: Alliance) => ({ success: true as const, alliance: toAlliance(value) })
