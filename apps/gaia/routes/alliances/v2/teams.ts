import { Elysia } from 'elysia'
import { db } from '../../../services/db.ts'
import { requireAuth } from '../../imperium/auth.ts'
import {
    allianceInclude, findTeam, freeId, mutateTeam, serializable, teamInclude, type Team
} from './data.ts'
import { canViewTeam, loadViewerAccess, teamViewFor } from './access.ts'
import { fail, handleError } from './errors.ts'
import { notifyAlliance, notifyTeam, teamMemberPeople } from './notify.ts'
import { INVALID_PLAYER, normalizeUuid, resolvePlayers, resolveTarget, userUuid } from './players.ts'
import * as s from './schemas.ts'

const assertLeader = (team: Team, uuid: string) => {
    if (team.leaderUuid !== uuid) fail(403, 'Only the team leader can perform this action')
}

const requireLedTeam = async (id: string, uuid: string) => assertLeader(await findTeam(db, id), uuid)

const requireName = (value: string) => value.trim() || fail(400, 'Name is required')

const respondTeam = async (team: Team, me: string) => {
    const access = await loadViewerAccess(db, me)
    return s.teamResponse(teamViewFor(access, team))
}

const rename = async (id: string, rawName: string, me: string) => {
    const team = await mutateTeam(id, async (tx, current) => {
        assertLeader(current, me)
        await tx.team.update({ where: { id }, data: { name: requireName(rawName) } })
    })
    notifyTeam(team, 'updated')
    return respondTeam(team, me)
}

const renameOptions = { params: s.idParams, body: s.teamBody, response: s.ok(s.teamResult) }

export const teamRoutes = new Elysia()
    .use(requireAuth)
    .onError(handleError)
    .get('/teams', async ({ user }) => {
        const me = userUuid(user)
        const access = await loadViewerAccess(db, me)
        const teamIds = [...access.myTeamIds, ...access.alliedTeamIds]
        const teams = await db.team.findMany({
            where: {
                OR: [
                    ...(teamIds.length > 0 ? [{ id: { in: teamIds } }] : []),
                    { playerInvites: { some: { playerUuid: me } } }
                ]
            },
            include: teamInclude,
            orderBy: [{ name: 'asc' }, { id: 'asc' }]
        })
        return {
            success: true as const,
            teams: teams.map((team) => s.toTeam(teamViewFor(access, team)))
        }
    }, { response: s.ok(s.teamList) })
    .post('/teams', async ({ body, set, user }) => {
        const me = userUuid(user)
        const name = requireName(body.name)
        const team = await serializable(async (tx) => tx.team.create({
            data: { id: await freeId(tx), name, leaderUuid: me, members: { create: { playerUuid: me } } },
            include: teamInclude
        }))
        set.status = 201
        return respondTeam(team, me)
    }, { body: s.teamBody, response: s.created(s.teamResult) })
    .get('/teams/:id', async ({ params, user }) => {
        const me = userUuid(user)
        const team = await findTeam(db, params.id)
        const access = await loadViewerAccess(db, me)
        if (!canViewTeam(access, team)) fail(404, 'Team not found')
        return s.teamResponse(teamViewFor(access, team))
    }, { params: s.idParams, response: s.ok(s.teamResult) })
    .put('/teams/:id', ({ params, body, user }) => rename(params.id, body.name, userUuid(user)), renameOptions)
    .patch('/teams/:id', ({ params, body, user }) => rename(params.id, body.name, userUuid(user)), renameOptions)
    .delete('/teams/:id', async ({ params, user }) => {
        const me = userUuid(user)
        const { team, alliances } = await serializable(async (tx) => {
            const team = await findTeam(tx, params.id)
            assertLeader(team, me)
            const affected = await tx.allianceV2.findMany({
                where: {
                    OR: [
                        { teams: { some: { teamId: team.id } } },
                        { teamInvites: { some: { teamId: team.id } } }
                    ]
                },
                select: { id: true }
            })
            const ids = affected.map((alliance) => alliance.id)
            await tx.team.delete({ where: { id: team.id } })
            await tx.allianceV2.updateMany({ where: { id: { in: ids } }, data: { updatedAt: new Date() } })
            const alliances = await tx.allianceV2.findMany({ where: { id: { in: ids } }, include: allianceInclude })
            return { team, alliances }
        })

        notifyTeam(team, 'deleted')
        await Promise.all(alliances.map((alliance) =>
            notifyAlliance(alliance, 'updated', { uuids: teamMemberPeople(team) })))
        return new Response(null, { status: 204 })
    }, { params: s.idParams, response: s.noContent })
    .post('/teams/:id/invites', async ({ params, body, user }) => {
        const me = userUuid(user)
        await requireLedTeam(params.id, me)
        const target = await resolveTarget(body)

        const team = await mutateTeam(params.id, async (tx, current) => {
            assertLeader(current, me)
            if (current.members.some((m) => m.playerUuid === target)) {
                fail(409, 'Player is already a member of this team')
            }
            if (current.playerInvites.some((i) => i.playerUuid === target)) {
                fail(409, 'Player has already been invited to this team')
            }
            await tx.teamPlayerInvite.create({
                data: { teamId: current.id, playerUuid: target, invitedByUuid: me }
            })
        })
        notifyTeam(team, 'updated')
        return respondTeam(team, me)
    }, { params: s.idParams, body: s.playerBody, response: s.ok(s.teamResult) })
    .post('/teams/:id/invites/bulk', async ({ params, body, user }) => {
        const me = userUuid(user)
        await requireLedTeam(params.id, me)
        const inputs = body.players ?? body.playerNames ?? body.usernames
            ?? fail(400, 'players must be an array of player names or UUIDs')
        const targets = await resolvePlayers(inputs)

        let invitedPlayers: { playerUuid: string; name: string }[] = []
        const team = await mutateTeam(params.id, async (tx, current) => {
            assertLeader(current, me)
            const taken = new Set([...current.members, ...current.playerInvites].map((e) => e.playerUuid))
            invitedPlayers = []
            for (const { uuid, name } of targets) {
                if (!uuid || taken.has(uuid)) continue
                taken.add(uuid)
                invitedPlayers.push({ playerUuid: uuid, name })
            }
            await tx.teamPlayerInvite.createMany({
                data: invitedPlayers.map(({ playerUuid }) => ({ teamId: current.id, playerUuid, invitedByUuid: me }))
            })
        })
        if (invitedPlayers.length > 0) notifyTeam(team, 'updated')
        return {
            ...(await respondTeam(team, me)),
            invited: invitedPlayers.length,
            skipped: targets.length - invitedPlayers.length,
            invitedPlayers
        }
    }, { params: s.idParams, body: s.bulkBody, response: s.ok(s.teamBulkResult) })
    .delete('/teams/:id/invites/:playerUuid', async ({ params, user }) => {
        const me = userUuid(user)
        const target = normalizeUuid(params.playerUuid)
        const team = await mutateTeam(params.id, async (tx, current) => {
            assertLeader(current, me)
            if (!target) return fail(400, INVALID_PLAYER)
            const { count } = await tx.teamPlayerInvite.deleteMany({
                where: { teamId: current.id, playerUuid: target }
            })
            if (count === 0) fail(404, 'Invite not found')
        })
        notifyTeam(team, 'updated', target ? [target] : [])
        return respondTeam(team, me)
    }, { params: s.playerParams, response: s.ok(s.teamResult) })
    .post('/teams/:id/invites/accept', async ({ params, user }) => {
        const me = userUuid(user)
        let alreadyMember = false
        const team = await mutateTeam(params.id, async (tx, current) => {
            alreadyMember = current.members.some((m) => m.playerUuid === me)
            if (!alreadyMember && !current.playerInvites.some((i) => i.playerUuid === me)) {
                fail(404, 'Invite not found')
            }
            await tx.teamPlayerInvite.deleteMany({ where: { teamId: current.id, playerUuid: me } })
            if (!alreadyMember) await tx.teamMember.create({ data: { teamId: current.id, playerUuid: me } })
        })
        if (alreadyMember) fail(409, 'You are already a member of this team')
        notifyTeam(team, 'updated')
        return respondTeam(team, me)
    }, { params: s.idParams, response: s.ok(s.teamResult) })
    .post('/teams/:id/invites/deny', async ({ params, user }) => {
        const me = userUuid(user)
        const team = await mutateTeam(params.id, async (tx, current) => {
            const { count } = await tx.teamPlayerInvite.deleteMany({ where: { teamId: current.id, playerUuid: me } })
            if (count === 0) fail(404, 'Invite not found')
        })
        notifyTeam(team, 'updated', [me])
        return respondTeam(team, me)
    }, { params: s.idParams, response: s.ok(s.teamResult) })
    .delete('/teams/:id/members/:playerUuid', async ({ params, user }) => {
        const me = userUuid(user)
        const target = normalizeUuid(params.playerUuid)
        const team = await mutateTeam(params.id, async (tx, current) => {
            assertLeader(current, me)
            if (!target) return fail(400, INVALID_PLAYER)
            if (target === current.leaderUuid) fail(403, 'The team leader cannot be removed')
            const { count } = await tx.teamMember.deleteMany({ where: { teamId: current.id, playerUuid: target } })
            if (count === 0) fail(404, 'Player is not a member of this team')
        })
        notifyTeam(team, 'updated', target ? [target] : [])
        return respondTeam(team, me)
    }, { params: s.playerParams, response: s.ok(s.teamResult) })
    .post('/teams/:id/leave', async ({ params, user }) => {
        const me = userUuid(user)
        const team = await mutateTeam(params.id, async (tx, current) => {
            if (current.leaderUuid === me) fail(403, 'The team leader cannot leave the team')
            const { count } = await tx.teamMember.deleteMany({ where: { teamId: current.id, playerUuid: me } })
            if (count === 0) fail(404, 'You are not a member of this team')
        })
        notifyTeam(team, 'updated', [me])
        return respondTeam(team, me)
    }, { params: s.idParams, response: s.ok(s.teamResult) })
    .post('/teams/:id/transfer', async ({ params, body, user }) => {
        const me = userUuid(user)
        await requireLedTeam(params.id, me)
        const target = await resolveTarget(body)

        const team = await mutateTeam(params.id, async (tx, current) => {
            assertLeader(current, me)
            if (!current.members.some((m) => m.playerUuid === target)) fail(404, 'Player is not a member of this team')
            if (target === current.leaderUuid) fail(400, 'Player is already the team leader')
            await tx.team.update({ where: { id: current.id }, data: { leaderUuid: target } })
        })
        notifyTeam(team, 'updated')
        return respondTeam(team, me)
    }, { params: s.idParams, body: s.playerBody, response: s.ok(s.teamResult) })
