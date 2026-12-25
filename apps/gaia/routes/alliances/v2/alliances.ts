import { Elysia } from 'elysia'
import { Prisma } from '../../../generated/prisma/client.ts'
import { db } from '../../../services/db.ts'
import { requireAuth } from '../../imperium/auth.ts'
import {
    allianceInclude, findAlliance, freeId, mutateAlliance, serializable, type Alliance, type Tx
} from './data.ts'
import { allianceViewFor, canViewAlliance, loadViewerAccess } from './access.ts'
import { fail, handleError } from './errors.ts'
import { notifyAlliance } from './notify.ts'
import { INVALID_PLAYER, normalizeUuid, resolvePlayers, resolveTarget, userUuid } from './players.ts'
import * as s from './schemas.ts'

const DEFAULT_COLOR = 0x55ff55

const assertOwner = (alliance: Alliance, uuid: string) => {
    if (alliance.ownerUuid !== uuid) fail(403, 'Only the alliance owner can perform this action')
}

const requireOwned = async (id: string, uuid: string) => assertOwner(await findAlliance(db, id), uuid)

const requireName = (value: string) => value.trim() || fail(400, 'Name is required')

const respondAlliance = async (alliance: Alliance, me: string) => {
    const access = await loadViewerAccess(db, me)
    return s.allianceResponse(allianceViewFor(access, alliance))
}

const findTeamLeader = async (tx: Tx, id: string) =>
    (await tx.team.findUnique({ where: { id }, select: { leaderUuid: true } }))?.leaderUuid
        ?? fail(404, 'Team not found')

type Changes = { name?: string; description?: string; color?: number }

const update = async (id: string, body: Changes, me: string) => {
    const data: Changes = {}
    const current = await findAlliance(db, id)
    assertOwner(current, me)
    if (body.name !== undefined) data.name = requireName(body.name)
    if (body.description !== undefined) data.description = body.description.trim()
    if (body.color !== undefined) data.color = body.color
    if (Object.keys(data).length === 0) return respondAlliance(current, me)

    const alliance = await mutateAlliance(id, async (tx, latest) => {
        assertOwner(latest, me)
        await tx.allianceV2.update({ where: { id }, data })
    })
    await notifyAlliance(alliance, 'updated')
    return respondAlliance(alliance, me)
}

const updateOptions = { params: s.idParams, body: s.updateAllianceBody, response: s.ok(s.allianceResult) }

const removeTeam = async (id: string, teamId: string, me: string, ownerAllowed: boolean) => {
    const alliance = await mutateAlliance(id, async (tx, current) => {
        const isLeader = (await findTeamLeader(tx, teamId)) === me
        if (!isLeader && !(ownerAllowed && current.ownerUuid === me)) {
            fail(403, ownerAllowed
                ? 'Only the alliance owner or team leader can remove this team'
                : 'Only the team leader can leave the alliance with this team')
        }
        const { count } = await tx.allianceV2Team.deleteMany({ where: { allianceId: id, teamId } })
        if (count === 0) fail(404, 'Team is not a member of this alliance')
    })
    await notifyAlliance(alliance, 'updated', { teamMemberIds: [teamId] })
    return respondAlliance(alliance, me)
}

export const allianceRoutes = new Elysia()
    .use(requireAuth)
    .onError(handleError)
    .get('/alliances', async ({ user }) => {
        const me = userUuid(user)
        const access = await loadViewerAccess(db, me)
        const or: Prisma.AllianceV2WhereInput[] = [
            { playerInvites: { some: { playerUuid: me } } }
        ]
        if (access.fullAllianceIds.size > 0) {
            or.push({ id: { in: [...access.fullAllianceIds] } })
        }
        if (access.ledTeamIds.size > 0) {
            or.push({ teamInvites: { some: { teamId: { in: [...access.ledTeamIds] } } } })
        }
        const alliances = await db.allianceV2.findMany({
            where: { OR: or },
            include: allianceInclude,
            orderBy: [{ name: 'asc' }, { id: 'asc' }]
        })
        return {
            success: true as const,
            alliances: alliances.map((alliance) => s.toAlliance(allianceViewFor(access, alliance)))
        }
    }, { response: s.ok(s.allianceList) })
    .post('/alliances', async ({ body, set, user }) => {
        const me = userUuid(user)
        const name = requireName(body.name)
        const description = body.description?.trim() ?? ''
        const color = body.color ?? DEFAULT_COLOR
        const alliance = await serializable(async (tx) => tx.allianceV2.create({
            data: {
                id: await freeId(tx), name, description, color, ownerUuid: me,
                members: { create: { playerUuid: me } }
            },
            include: allianceInclude
        }))
        set.status = 201
        return respondAlliance(alliance, me)
    }, { body: s.createAllianceBody, response: s.created(s.allianceResult) })
    .get('/alliances/:id', async ({ params, user }) => {
        const me = userUuid(user)
        const alliance = await findAlliance(db, params.id)
        const access = await loadViewerAccess(db, me)
        if (!canViewAlliance(access, alliance)) fail(404, 'Alliance not found')
        return s.allianceResponse(allianceViewFor(access, alliance))
    }, { params: s.idParams, response: s.ok(s.allianceResult) })
    .put('/alliances/:id', ({ params, body, user }) => update(params.id, body, userUuid(user)), updateOptions)
    .patch('/alliances/:id', ({ params, body, user }) => update(params.id, body, userUuid(user)), updateOptions)
    .delete('/alliances/:id', async ({ params, user }) => {
        const me = userUuid(user)
        const alliance = await serializable(async (tx) => {
            const current = await findAlliance(tx, params.id)
            assertOwner(current, me)
            await tx.allianceV2.delete({ where: { id: current.id } })
            return current
        })
        await notifyAlliance(alliance, 'deleted')
        return new Response(null, { status: 204 })
    }, { params: s.idParams, response: s.noContent })
    .post('/alliances/:id/team-invites', async ({ params, body, user }) => {
        const me = userUuid(user)
        const teamId = body.teamId.trim()
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            await findTeamLeader(tx, teamId)
            if (current.teams.some((e) => e.teamId === teamId)) fail(409, 'Team is already a member of this alliance')
            if (current.teamInvites.some((i) => i.teamId === teamId)) {
                fail(409, 'Team has already been invited to this alliance')
            }
            await tx.allianceV2TeamInvite.create({ data: { allianceId: current.id, teamId, invitedByUuid: me } })
        })
        await notifyAlliance(alliance, 'updated')
        return respondAlliance(alliance, me)
    }, { params: s.idParams, body: s.inviteTeamBody, response: s.ok(s.allianceResult) })
    .delete('/alliances/:id/team-invites/:teamId', async ({ params, user }) => {
        const me = userUuid(user)
        const { teamId } = params
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            const { count } = await tx.allianceV2TeamInvite.deleteMany({ where: { allianceId: current.id, teamId } })
            if (count === 0) fail(404, 'Invite not found')
        })
        await notifyAlliance(alliance, 'updated', { teamIds: [teamId] })
        return respondAlliance(alliance, me)
    }, { params: s.teamIdParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/team-invites/:teamId/accept', async ({ params, user }) => {
        const me = userUuid(user)
        const { teamId } = params
        let alreadyMember = false
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            if ((await findTeamLeader(tx, teamId)) !== me) fail(403, 'Only the team leader can accept this invite')
            alreadyMember = current.teams.some((e) => e.teamId === teamId)
            if (!alreadyMember && !current.teamInvites.some((i) => i.teamId === teamId)) {
                fail(404, 'Invite not found')
            }
            await tx.allianceV2TeamInvite.deleteMany({ where: { allianceId: current.id, teamId } })
            if (!alreadyMember) await tx.allianceV2Team.create({ data: { allianceId: current.id, teamId } })
        })
        if (alreadyMember) fail(409, 'Team is already a member of this alliance')
        await notifyAlliance(alliance, 'updated')
        return respondAlliance(alliance, me)
    }, { params: s.teamIdParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/team-invites/:teamId/deny', async ({ params, user }) => {
        const me = userUuid(user)
        const { teamId } = params
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            if ((await findTeamLeader(tx, teamId)) !== me) fail(403, 'Only the team leader can deny this invite')
            const { count } = await tx.allianceV2TeamInvite.deleteMany({ where: { allianceId: current.id, teamId } })
            if (count === 0) fail(404, 'Invite not found')
        })
        await notifyAlliance(alliance, 'updated', { teamIds: [teamId] })
        return respondAlliance(alliance, me)
    }, { params: s.teamIdParams, response: s.ok(s.allianceResult) })
    .delete('/alliances/:id/teams/:teamId',
        ({ params, user }) => removeTeam(params.id, params.teamId, userUuid(user), true),
        { params: s.teamIdParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/teams/:teamId/leave',
        ({ params, user }) => removeTeam(params.id, params.teamId, userUuid(user), false),
        { params: s.teamIdParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/player-invites', async ({ params, body, user }) => {
        const me = userUuid(user)
        await requireOwned(params.id, me)
        const target = await resolveTarget(body)

        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            if (current.members.some((m) => m.playerUuid === target)) {
                fail(409, 'Player is already a member of this alliance')
            }
            if (current.playerInvites.some((i) => i.playerUuid === target)) {
                fail(409, 'Player has already been invited to this alliance')
            }
            await tx.allianceV2PlayerInvite.create({
                data: { allianceId: current.id, playerUuid: target, invitedByUuid: me }
            })
        })
        await notifyAlliance(alliance, 'updated')
        return respondAlliance(alliance, me)
    }, { params: s.idParams, body: s.playerBody, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/player-invites/bulk', async ({ params, body, user }) => {
        const me = userUuid(user)
        await requireOwned(params.id, me)
        const inputs = body.players ?? body.playerNames ?? body.usernames
            ?? fail(400, 'players must be an array of player names or UUIDs')
        const targets = await resolvePlayers(inputs)

        let invitedPlayers: { playerUuid: string; name: string }[] = []
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            const taken = new Set([...current.members, ...current.playerInvites].map((e) => e.playerUuid))
            invitedPlayers = []
            for (const { uuid, name } of targets) {
                if (!uuid || taken.has(uuid)) continue
                taken.add(uuid)
                invitedPlayers.push({ playerUuid: uuid, name })
            }
            await tx.allianceV2PlayerInvite.createMany({
                data: invitedPlayers.map(({ playerUuid }) => ({ allianceId: current.id, playerUuid, invitedByUuid: me }))
            })
        })
        if (invitedPlayers.length > 0) await notifyAlliance(alliance, 'updated')
        return {
            ...(await respondAlliance(alliance, me)),
            invited: invitedPlayers.length,
            skipped: targets.length - invitedPlayers.length,
            invitedPlayers
        }
    }, { params: s.idParams, body: s.bulkBody, response: s.ok(s.allianceBulkResult) })
    .delete('/alliances/:id/player-invites/:playerUuid', async ({ params, user }) => {
        const me = userUuid(user)
        const target = normalizeUuid(params.playerUuid)
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            if (!target) return fail(400, INVALID_PLAYER)
            const { count } = await tx.allianceV2PlayerInvite.deleteMany({
                where: { allianceId: current.id, playerUuid: target }
            })
            if (count === 0) fail(404, 'Invite not found')
        })
        await notifyAlliance(alliance, 'updated', { uuids: target ? [target] : [] })
        return respondAlliance(alliance, me)
    }, { params: s.playerParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/player-invites/accept', async ({ params, user }) => {
        const me = userUuid(user)
        let alreadyMember = false
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            alreadyMember = current.members.some((m) => m.playerUuid === me)
            if (!alreadyMember && !current.playerInvites.some((i) => i.playerUuid === me)) {
                fail(404, 'Invite not found')
            }
            await tx.allianceV2PlayerInvite.deleteMany({ where: { allianceId: current.id, playerUuid: me } })
            if (!alreadyMember) await tx.allianceV2Member.create({ data: { allianceId: current.id, playerUuid: me } })
        })
        if (alreadyMember) fail(409, 'You are already a member of this alliance')
        await notifyAlliance(alliance, 'updated')
        return respondAlliance(alliance, me)
    }, { params: s.idParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/player-invites/deny', async ({ params, user }) => {
        const me = userUuid(user)
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            const { count } = await tx.allianceV2PlayerInvite.deleteMany({
                where: { allianceId: current.id, playerUuid: me }
            })
            if (count === 0) fail(404, 'Invite not found')
        })
        await notifyAlliance(alliance, 'updated', { uuids: [me] })
        return respondAlliance(alliance, me)
    }, { params: s.idParams, response: s.ok(s.allianceResult) })
    .delete('/alliances/:id/members/:playerUuid', async ({ params, user }) => {
        const me = userUuid(user)
        const target = normalizeUuid(params.playerUuid)
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            assertOwner(current, me)
            if (!target) return fail(400, INVALID_PLAYER)
            if (target === current.ownerUuid) fail(403, 'The alliance owner cannot be removed')
            const { count } = await tx.allianceV2Member.deleteMany({
                where: { allianceId: current.id, playerUuid: target }
            })
            if (count === 0) fail(404, 'Player is not a member of this alliance')
        })
        await notifyAlliance(alliance, 'updated', { uuids: target ? [target] : [] })
        return respondAlliance(alliance, me)
    }, { params: s.playerParams, response: s.ok(s.allianceResult) })
    .post('/alliances/:id/leave', async ({ params, user }) => {
        const me = userUuid(user)
        const alliance = await mutateAlliance(params.id, async (tx, current) => {
            if (current.ownerUuid === me) fail(403, 'The alliance owner cannot leave the alliance')
            const { count } = await tx.allianceV2Member.deleteMany({ where: { allianceId: current.id, playerUuid: me } })
            if (count === 0) fail(404, 'You are not a member of this alliance')
        })
        await notifyAlliance(alliance, 'updated', { uuids: [me] })
        return respondAlliance(alliance, me)
    }, { params: s.idParams, response: s.ok(s.allianceResult) })
