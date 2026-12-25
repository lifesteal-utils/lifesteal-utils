import './setup.ts'
import { afterAll, beforeEach, describe, expect, jest, test } from '@jest/globals'
import { Elysia } from 'elysia'
import { alliancesV2Router } from '../routes/alliances/v2/alliancesV2.ts'
import { alliancesRouter } from '../routes/alliances/v1/alliances.ts'
import { gatewayHub } from '../routes/gateway.ts'
import { db } from '../services/db.ts'
import { createTestJwt } from './utils/jwt.ts'

const app = new Elysia().use(alliancesV2Router).use(alliancesRouter)

const owner = {
    uuid: '11111111111141118111111111111111',
    name: 'OwnerPlayer'
}
const member = {
    uuid: '22222222222242228222222222222222',
    name: 'MemberPlayer'
}
const extra = {
    uuid: '33333333333343338333333333333333',
    name: 'ExtraPlayer'
}
const outsider = {
    uuid: '44444444444444448444444444444444',
    name: 'OutsiderPlayer'
}

type JsonResponse = Record<string, any>

const request = async (
    path: string,
    options: {
        method?: string
        user?: { uuid: string; name: string }
        body?: unknown
    } = {}
) => {
    const headers: Record<string, string> = {}
    if (options.user) {
        headers.Authorization = `Bearer ${createTestJwt(options.user.uuid, options.user.name)}`
    }
    if (options.body !== undefined) {
        headers['Content-Type'] = 'application/json'
    }
    const response = await app.handle(
        new Request(`http://localhost${path}`, {
            method: options.method ?? 'GET',
            headers,
            body: options.body === undefined ? undefined : JSON.stringify(options.body)
        })
    )
    const text = await response.text()
    let json: JsonResponse | null = null
    if (text) {
        try {
            json = JSON.parse(text) as JsonResponse
        } catch {
            throw new Error(`Invalid JSON response (${response.status}): ${text}`)
        }
    }
    return { response, json }
}

describe('Alliances v2 API', () => {
    beforeEach(async () => {
        await db.allianceV2.deleteMany()
        await db.team.deleteMany()
        await db.allianceSubscription.deleteMany()
        await db.alliance.deleteMany()
    })

    afterAll(async () => {
        await db.allianceV2.deleteMany()
        await db.team.deleteMany()
        await db.allianceSubscription.deleteMany()
        await db.alliance.deleteMany()
    })

    test('requires authentication', async () => {
        const { response } = await request('/v2/teams')
        expect(response.status).toBe(401)
    })

    test('supports creating, renaming, and disbanding teams', async () => {
        const create = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Alpha Team' }
        })
        expect(create.response.status).toBe(201)
        expect(create.json?.success).toBe(true)
        expect(create.json?.team.id).toMatch(/^[A-Za-z0-9]{3}$/)
        expect(create.json?.team.name).toBe('Alpha Team')
        expect(create.json?.team.leaderUuid).toBe(owner.uuid)
        expect(create.json?.team.memberUuids).toEqual([owner.uuid])

        const sameNameTeam = await request('/v2/teams', {
            method: 'POST',
            user: member,
            body: { name: 'alpha team' }
        })
        expect(sameNameTeam.response.status).toBe(201)
        expect(sameNameTeam.json?.team.id).not.toBe(create.json?.team.id)

        const teamId = create.json?.team.id as string
        const forbiddenRename = await request(`/v2/teams/${teamId}`, {
            method: 'PATCH',
            user: member,
            body: { name: 'Hijacked' }
        })
        expect(forbiddenRename.response.status).toBe(403)

        const rename = await request(`/v2/teams/${teamId}`, {
            method: 'PUT',
            user: owner,
            body: { name: 'Renamed Team' }
        })
        expect(rename.response.status).toBe(200)
        expect(rename.json?.team.name).toBe('Renamed Team')

        const disband = await request(`/v2/teams/${teamId}`, {
            method: 'DELETE',
            user: owner
        })
        expect(disband.response.status).toBe(204)

        const missing = await request(`/v2/teams/${teamId}`, {
            user: owner
        })
        expect(missing.response.status).toBe(404)
    })

    test('allows duplicate team and alliance names because ids are the identity', async () => {
        const teamA = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Shared Name' }
        })
        const teamB = await request('/v2/teams', {
            method: 'POST',
            user: member,
            body: { name: 'shared name' }
        })
        expect(teamA.response.status).toBe(201)
        expect(teamB.response.status).toBe(201)
        expect(teamB.json?.team.id).not.toBe(teamA.json?.team.id)

        const allianceA = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: { name: 'Shared Name' }
        })
        const allianceB = await request('/v2/alliances', {
            method: 'POST',
            user: member,
            body: { name: 'shared name' }
        })
        expect(allianceA.response.status).toBe(201)
        expect(allianceB.response.status).toBe(201)
        expect(allianceB.json?.alliance.id).not.toBe(allianceA.json?.alliance.id)

        const renameTeam = await request(`/v2/teams/${teamB.json?.team.id}`, {
            method: 'PUT',
            user: member,
            body: { name: 'Shared Name' }
        })
        expect(renameTeam.response.status).toBe(200)
        expect(renameTeam.json?.team.name).toBe('Shared Name')

        const renameAlliance = await request(`/v2/alliances/${allianceB.json?.alliance.id}`, {
            method: 'PATCH',
            user: member,
            body: { name: 'Shared Name' }
        })
        expect(renameAlliance.response.status).toBe(200)
        expect(renameAlliance.json?.alliance.name).toBe('Shared Name')
    })

    test('handles team invites, membership, kick, leave, and leadership transfer', async () => {
        const create = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Beta Team' }
        })
        const teamId = create.json?.team.id as string

        const selfInvite = await request(`/v2/teams/${teamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: owner.uuid }
        })
        expect(selfInvite.response.status).toBe(409)

        const invite = await request(`/v2/teams/${teamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: member.uuid }
        })
        expect(invite.response.status).toBe(200)
        expect(invite.json?.team.pendingPlayerInvites).toHaveLength(1)
        expect(invite.json?.team.pendingPlayerInvites[0].playerUuid).toBe(member.uuid)

        const duplicateInvite = await request(`/v2/teams/${teamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: member.uuid }
        })
        expect(duplicateInvite.response.status).toBe(409)

        const accept = await request(`/v2/teams/${teamId}/invites/accept`, {
            method: 'POST',
            user: member
        })
        expect(accept.response.status).toBe(200)
        expect(accept.json?.team.memberUuids).toEqual([owner.uuid, member.uuid])
        expect(accept.json?.team.pendingPlayerInvites).toHaveLength(0)

        const bulkInvite = await request(`/v2/teams/${teamId}/invites/bulk`, {
            method: 'POST',
            user: owner,
            body: { players: [extra.uuid, outsider.uuid, extra.uuid] }
        })
        expect(bulkInvite.response.status).toBe(200)
        expect(bulkInvite.json?.invited).toBe(2)
        expect(bulkInvite.json?.skipped).toBe(1)
        expect(bulkInvite.json?.invitedPlayers).toEqual([
            { playerUuid: extra.uuid, name: '' },
            { playerUuid: outsider.uuid, name: '' }
        ])

        const cancelInvite = await request(`/v2/teams/${teamId}/invites/${outsider.uuid}`, {
            method: 'DELETE',
            user: owner
        })
        expect(cancelInvite.response.status).toBe(200)
        expect(cancelInvite.json?.team.pendingPlayerInvites).toHaveLength(1)

        const acceptExtra = await request(`/v2/teams/${teamId}/invites/accept`, {
            method: 'POST',
            user: extra
        })
        expect(acceptExtra.json?.team.memberUuids).toEqual([owner.uuid, member.uuid, extra.uuid])

        const leaderLeave = await request(`/v2/teams/${teamId}/leave`, {
            method: 'POST',
            user: owner
        })
        expect(leaderLeave.response.status).toBe(403)

        const transfer = await request(`/v2/teams/${teamId}/transfer`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: member.uuid }
        })
        expect(transfer.response.status).toBe(200)
        expect(transfer.json?.team.leaderUuid).toBe(member.uuid)

        const kick = await request(`/v2/teams/${teamId}/members/${extra.uuid}`, {
            method: 'DELETE',
            user: member
        })
        expect(kick.response.status).toBe(200)
        expect(kick.json?.team.memberUuids).toEqual([owner.uuid, member.uuid])

        const kickLeader = await request(`/v2/teams/${teamId}/members/${member.uuid}`, {
            method: 'DELETE',
            user: member
        })
        expect(kickLeader.response.status).toBe(403)

        const leave = await request(`/v2/teams/${teamId}/leave`, {
            method: 'POST',
            user: owner
        })
        expect(leave.response.status).toBe(200)
        expect(leave.json?.team.memberUuids).toEqual([])
        expect(leave.json?.team.pendingPlayerInvites).toEqual([])
    })

    test('returns resolved usernames for bulk invites', async () => {
        const create = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Resolved Invite Team' }
        })
        const teamId = create.json?.team.id as string

        const fetchSpy = jest.spyOn(globalThis, 'fetch').mockResolvedValue(
            new Response(JSON.stringify([{ id: extra.uuid, name: 'ExtraPlayer' }]), {
                status: 200,
                headers: { 'Content-Type': 'application/json' }
            })
        )
        try {
            const bulkInvite = await request(`/v2/teams/${teamId}/invites/bulk`, {
                method: 'POST',
                user: owner,
                body: { players: ['ExtraPlayer'] }
            })
            expect(bulkInvite.response.status).toBe(200)
            expect(bulkInvite.json?.invited).toBe(1)
            expect(bulkInvite.json?.invitedPlayers).toEqual([
                { playerUuid: extra.uuid, name: 'ExtraPlayer' }
            ])
        } finally {
            fetchSpy.mockRestore()
        }
    })

    test('handles alliance lifecycle with team and player invites', async () => {
        const teamCreate = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Alliance Team' }
        })
        const teamId = teamCreate.json?.team.id as string

        const create = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: {
                name: 'Grand Alliance',
                description: '  A test alliance  ',
                color: 0x123456
            }
        })
        expect(create.response.status).toBe(201)
        expect(create.json?.alliance.name).toBe('Grand Alliance')
        expect(create.json?.alliance.description).toBe('A test alliance')
        expect(create.json?.alliance.color).toBe(0x123456)
        expect(create.json?.alliance.ownerUuid).toBe(owner.uuid)
        expect(create.json?.alliance.individualMemberUuids).toEqual([owner.uuid])

        const allianceId = create.json?.alliance.id as string

        const forbiddenUpdate = await request(`/v2/alliances/${allianceId}`, {
            method: 'PUT',
            user: member,
            body: { name: 'Not Allowed' }
        })
        expect(forbiddenUpdate.response.status).toBe(403)

        const update = await request(`/v2/alliances/${allianceId}`, {
            method: 'PATCH',
            user: owner,
            body: { description: 'Updated description' }
        })
        expect(update.response.status).toBe(200)
        expect(update.json?.alliance.description).toBe('Updated description')
        expect(update.json?.alliance.name).toBe('Grand Alliance')

        const inviteTeam = await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId }
        })
        expect(inviteTeam.response.status).toBe(200)
        expect(inviteTeam.json?.alliance.pendingTeamInvites).toHaveLength(1)

        const nonLeaderAccept = await request(
            `/v2/alliances/${allianceId}/team-invites/${teamId}/accept`,
            {
                method: 'POST',
                user: outsider
            }
        )
        expect(nonLeaderAccept.response.status).toBe(403)

        const acceptTeamInvite = await request(
            `/v2/alliances/${allianceId}/team-invites/${teamId}/accept`,
            {
                method: 'POST',
                user: owner
            }
        )
        expect(acceptTeamInvite.response.status).toBe(200)
        expect(acceptTeamInvite.json?.alliance.memberTeamIds).toEqual([teamId])
        expect(acceptTeamInvite.json?.alliance.pendingTeamInvites).toHaveLength(0)

        const invitePlayer = await request(`/v2/alliances/${allianceId}/player-invites`, {
            method: 'POST',
            user: owner,
            body: { player: member.uuid }
        })
        expect(invitePlayer.response.status).toBe(200)
        expect(invitePlayer.json?.alliance.pendingPlayerInvites).toHaveLength(1)

        const acceptPlayerInvite = await request(
            `/v2/alliances/${allianceId}/player-invites/accept`,
            {
                method: 'POST',
                user: member
            }
        )
        expect(acceptPlayerInvite.response.status).toBe(200)
        expect(acceptPlayerInvite.json?.alliance.individualMemberUuids).toContain(member.uuid)
        expect(acceptPlayerInvite.json?.alliance.pendingPlayerInvites).toHaveLength(0)

        const removePlayer = await request(
            `/v2/alliances/${allianceId}/members/${member.uuid}`,
            {
                method: 'DELETE',
                user: owner
            }
        )
        expect(removePlayer.response.status).toBe(200)
        expect(removePlayer.json?.alliance.individualMemberUuids).toEqual([owner.uuid])

        const removeOwner = await request(
            `/v2/alliances/${allianceId}/members/${owner.uuid}`,
            {
                method: 'DELETE',
                user: owner
            }
        )
        expect(removeOwner.response.status).toBe(403)

        const teamLeave = await request(`/v2/alliances/${allianceId}/teams/${teamId}/leave`, {
            method: 'POST',
            user: owner
        })
        expect(teamLeave.response.status).toBe(200)
        expect(teamLeave.json?.alliance.memberTeamIds).toEqual([])

        const deleteAlliance = await request(`/v2/alliances/${allianceId}`, {
            method: 'DELETE',
            user: owner
        })
        expect(deleteAlliance.response.status).toBe(204)

        const deleted = await request(`/v2/alliances/${allianceId}`, {
            user: owner
        })
        expect(deleted.response.status).toBe(404)
    })

    test('removes disbanded teams from alliances', async () => {
        const teamCreate = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Linked Team' }
        })
        const teamId = teamCreate.json?.team.id as string

        const allianceCreate = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: { name: 'Linked Alliance' }
        })
        const allianceId = allianceCreate.json?.alliance.id as string

        await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId }
        })
        await request(`/v2/alliances/${allianceId}/team-invites/${teamId}/accept`, {
            method: 'POST',
            user: owner
        })

        const disband = await request(`/v2/teams/${teamId}`, {
            method: 'DELETE',
            user: owner
        })
        expect(disband.response.status).toBe(204)

        const alliance = await request(`/v2/alliances/${allianceId}`, {
            user: owner
        })
        expect(alliance.json?.alliance.memberTeamIds).toEqual([])
    })

    test('restricts team data to members, pending invitees, and members of allied alliances', async () => {
        const create = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Private Team' }
        })
        const teamId = create.json?.team.id as string

        const inviteMember = await request(`/v2/teams/${teamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: member.uuid }
        })
        expect(inviteMember.response.status).toBe(200)
        const inviteExtra = await request(`/v2/teams/${teamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: extra.uuid }
        })
        expect(inviteExtra.response.status).toBe(200)

        const outsiderList = await request('/v2/teams', { user: outsider })
        expect(outsiderList.response.status).toBe(200)
        expect(outsiderList.json?.teams).toEqual([])
        const outsiderDetail = await request(`/v2/teams/${teamId}`, { user: outsider })
        expect(outsiderDetail.response.status).toBe(404)

        const memberList = await request('/v2/teams', { user: member })
        expect(memberList.response.status).toBe(200)
        expect(memberList.json?.teams).toHaveLength(1)
        expect(memberList.json?.teams[0].id).toBe(teamId)
        expect(memberList.json?.teams[0].memberUuids).toEqual([])
        expect(memberList.json?.teams[0].pendingPlayerInvites).toEqual([
            expect.objectContaining({ playerUuid: member.uuid })
        ])

        const memberDetail = await request(`/v2/teams/${teamId}`, { user: member })
        expect(memberDetail.response.status).toBe(200)
        expect(memberDetail.json?.team.memberUuids).toEqual([])
        expect(memberDetail.json?.team.pendingPlayerInvites).toHaveLength(1)
        expect(memberDetail.json?.team.pendingPlayerInvites[0].playerUuid).toBe(member.uuid)

        const accept = await request(`/v2/teams/${teamId}/invites/accept`, {
            method: 'POST',
            user: member
        })
        expect(accept.response.status).toBe(200)
        expect(accept.json?.team.memberUuids).toEqual([owner.uuid, member.uuid])
        expect(accept.json?.team.pendingPlayerInvites.map((invite: any) => invite.playerUuid))
            .toEqual([extra.uuid])

        const leave = await request(`/v2/teams/${teamId}/leave`, {
            method: 'POST',
            user: member
        })
        expect(leave.response.status).toBe(200)
        expect(leave.json?.team.memberUuids).toEqual([])
        expect(leave.json?.team.pendingPlayerInvites).toEqual([])

        const afterLeave = await request(`/v2/teams/${teamId}`, { user: member })
        expect(afterLeave.response.status).toBe(404)
    })

    test('restricts alliance data to members and shows pending invitees only their own invite', async () => {
        const ownTeam = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Owner Team' }
        })
        const memberTeam = await request('/v2/teams', {
            method: 'POST',
            user: member,
            body: { name: 'Member Team' }
        })
        const extraTeam = await request('/v2/teams', {
            method: 'POST',
            user: extra,
            body: { name: 'Extra Team' }
        })
        const ownerTeamId = ownTeam.json?.team.id as string
        const memberTeamId = memberTeam.json?.team.id as string
        const extraTeamId = extraTeam.json?.team.id as string

        const create = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: { name: 'Private Alliance' }
        })
        expect(create.response.status).toBe(201)
        const allianceId = create.json?.alliance.id as string

        const inviteMemberTeam = await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: memberTeamId }
        })
        expect(inviteMemberTeam.response.status).toBe(200)
        const inviteExtraTeam = await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: extraTeamId }
        })
        expect(inviteExtraTeam.response.status).toBe(200)
        const inviteOwnerTeam = await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: ownerTeamId }
        })
        expect(inviteOwnerTeam.response.status).toBe(200)
        const acceptOwnerTeam = await request(`/v2/alliances/${allianceId}/team-invites/${ownerTeamId}/accept`, {
            method: 'POST',
            user: owner
        })
        expect(acceptOwnerTeam.response.status).toBe(200)
        expect(acceptOwnerTeam.json?.alliance.memberTeamIds).toEqual([ownerTeamId])

        const ownerView = await request(`/v2/alliances/${allianceId}`, { user: owner })
        expect(ownerView.json?.alliance.pendingTeamInvites.map((invite: any) => invite.teamId).sort())
            .toEqual([memberTeamId, extraTeamId].sort())

        const outsiderList = await request('/v2/alliances', { user: outsider })
        expect(outsiderList.response.status).toBe(200)
        expect(outsiderList.json?.alliances).toEqual([])
        const outsiderDetail = await request(`/v2/alliances/${allianceId}`, { user: outsider })
        expect(outsiderDetail.response.status).toBe(404)

        const pendingTeamView = await request(`/v2/alliances/${allianceId}`, { user: member })
        expect(pendingTeamView.response.status).toBe(200)
        expect(pendingTeamView.json?.alliance.memberTeamIds).toEqual([])
        expect(pendingTeamView.json?.alliance.individualMemberUuids).toEqual([])
        expect(pendingTeamView.json?.alliance.pendingTeamInvites.map((invite: any) => invite.teamId))
            .toEqual([memberTeamId])
        expect(pendingTeamView.json?.alliance.pendingPlayerInvites).toEqual([])
        const pendingTeamTeams = await request('/v2/teams', { user: member })
        expect(pendingTeamTeams.json?.teams.map((team: any) => team.id)).toEqual([memberTeamId])
        const pendingTeamOtherTeam = await request(`/v2/teams/${ownerTeamId}`, { user: member })
        expect(pendingTeamOtherTeam.response.status).toBe(404)

        const acceptTeam = await request(`/v2/alliances/${allianceId}/team-invites/${memberTeamId}/accept`, {
            method: 'POST',
            user: member
        })
        expect(acceptTeam.response.status).toBe(200)
        expect(acceptTeam.json?.alliance.memberTeamIds.slice().sort())
            .toEqual([ownerTeamId, memberTeamId].sort())
        expect(acceptTeam.json?.alliance.individualMemberUuids).toEqual([owner.uuid])
        expect(acceptTeam.json?.alliance.pendingTeamInvites.map((invite: any) => invite.teamId))
            .toEqual([extraTeamId])

        const memberTeams = await request('/v2/teams', { user: member })
        expect(memberTeams.json?.teams.map((team: any) => team.id).sort())
            .toEqual([ownerTeamId, memberTeamId].sort())
        const alliedTeam = await request(`/v2/teams/${ownerTeamId}`, { user: member })
        expect(alliedTeam.response.status).toBe(200)
        expect(alliedTeam.json?.team.memberUuids).toEqual([owner.uuid])

        const invitePlayer = await request(`/v2/alliances/${allianceId}/player-invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: outsider.uuid }
        })
        expect(invitePlayer.response.status).toBe(200)

        const pendingPlayerView = await request(`/v2/alliances/${allianceId}`, { user: outsider })
        expect(pendingPlayerView.response.status).toBe(200)
        expect(pendingPlayerView.json?.alliance.memberTeamIds).toEqual([])
        expect(pendingPlayerView.json?.alliance.individualMemberUuids).toEqual([])
        expect(pendingPlayerView.json?.alliance.pendingTeamInvites).toEqual([])
        expect(pendingPlayerView.json?.alliance.pendingPlayerInvites.map((invite: any) => invite.playerUuid))
            .toEqual([outsider.uuid])
        const pendingPlayerTeams = await request('/v2/teams', { user: outsider })
        expect(pendingPlayerTeams.json?.teams).toEqual([])

        const acceptPlayer = await request(`/v2/alliances/${allianceId}/player-invites/accept`, {
            method: 'POST',
            user: outsider
        })
        expect(acceptPlayer.response.status).toBe(200)
        expect(acceptPlayer.json?.alliance.individualMemberUuids.sort())
            .toEqual([owner.uuid, outsider.uuid].sort())
        expect(acceptPlayer.json?.alliance.memberTeamIds.slice().sort())
            .toEqual([ownerTeamId, memberTeamId].sort())
        expect(acceptPlayer.json?.alliance.pendingPlayerInvites).toEqual([])

        const outsiderTeams = await request('/v2/teams', { user: outsider })
        expect(outsiderTeams.json?.teams.map((team: any) => team.id).sort())
            .toEqual([ownerTeamId, memberTeamId].sort())

        const leave = await request(`/v2/alliances/${allianceId}/leave`, {
            method: 'POST',
            user: outsider
        })
        expect(leave.response.status).toBe(200)
        expect(leave.json?.alliance.individualMemberUuids).toEqual([])
        expect(leave.json?.alliance.memberTeamIds).toEqual([])
        expect(leave.json?.alliance.pendingPlayerInvites).toEqual([])
        const afterLeave = await request(`/v2/alliances/${allianceId}`, { user: outsider })
        expect(afterLeave.response.status).toBe(404)
    })

    test('alliance notifications exclude pending team invitees who are not alliance members', async () => {
        const ownerTeam = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Notify Owner Team' }
        })
        const ownerTeamId = ownerTeam.json?.team.id as string
        await request(`/v2/teams/${ownerTeamId}/invites`, {
            method: 'POST',
            user: owner,
            body: { playerUuid: member.uuid }
        })

        const create = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: { name: 'Notify Alliance' }
        })
        const allianceId = create.json?.alliance.id as string
        await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: ownerTeamId }
        })
        const accept = await request(`/v2/alliances/${allianceId}/team-invites/${ownerTeamId}/accept`, {
            method: 'POST',
            user: owner
        })
        expect(accept.response.status).toBe(200)

        const notifySpy = jest.spyOn(gatewayHub, 'notifyUser').mockImplementation(() => { })
        try {
            const update = await request(`/v2/alliances/${allianceId}`, {
                method: 'PATCH',
                user: owner,
                body: { description: 'Notify update' }
            })
            expect(update.response.status).toBe(200)
            const notified = notifySpy.mock.calls.map(([uuid]) => uuid)
            expect(notified).toContain(owner.uuid)
            expect(notified).not.toContain(member.uuid)
        } finally {
            notifySpy.mockRestore()
        }
    })

    test('notifies all members of a team removed from an alliance', async () => {
        const ownerTeam = await request('/v2/teams', {
            method: 'POST',
            user: owner,
            body: { name: 'Notify Removed Team Owner' }
        })
        const ownerTeamId = ownerTeam.json?.team.id as string
        const memberTeam = await request('/v2/teams', {
            method: 'POST',
            user: member,
            body: { name: 'Notify Removed Team' }
        })
        const memberTeamId = memberTeam.json?.team.id as string
        await request(`/v2/teams/${memberTeamId}/invites`, {
            method: 'POST',
            user: member,
            body: { playerUuid: extra.uuid }
        })
        await request(`/v2/teams/${memberTeamId}/invites/accept`, {
            method: 'POST',
            user: extra
        })

        const create = await request('/v2/alliances', {
            method: 'POST',
            user: owner,
            body: { name: 'Notify Removal Alliance' }
        })
        const allianceId = create.json?.alliance.id as string
        await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: ownerTeamId }
        })
        await request(`/v2/alliances/${allianceId}/team-invites/${ownerTeamId}/accept`, {
            method: 'POST',
            user: owner
        })
        await request(`/v2/alliances/${allianceId}/team-invites`, {
            method: 'POST',
            user: owner,
            body: { teamId: memberTeamId }
        })
        await request(`/v2/alliances/${allianceId}/team-invites/${memberTeamId}/accept`, {
            method: 'POST',
            user: member
        })

        const notifySpy = jest.spyOn(gatewayHub, 'notifyUser').mockImplementation(() => { })
        try {
            const remove = await request(`/v2/alliances/${allianceId}/teams/${memberTeamId}`, {
                method: 'DELETE',
                user: owner
            })
            expect(remove.response.status).toBe(200)
            const notified = notifySpy.mock.calls.map(([uuid]) => uuid)
            expect(notified).toContain(member.uuid)
            expect(notified).toContain(extra.uuid)
        } finally {
            notifySpy.mockRestore()
        }
    })

    test('keeps the v1 alliances API working alongside v2', async () => {
        const createV1 = await request('/v1/alliances', {
            method: 'POST',
            user: owner,
            body: {
                subscriptionPermission: 'MEMBERS',
                data: {
                    name: 'Legacy Alliance',
                    description: 'v1 still works',
                    color: 0x33aaee,
                    lists: [
                        {
                            id: 'main',
                            name: 'Main',
                            prefix: '[L]',
                            members: [
                                {
                                    uuid: owner.uuid,
                                    addedAt: Date.now()
                                }
                            ]
                        }
                    ]
                }
            }
        })
        expect(createV1.response.status).toBe(201)
        expect(createV1.json?.alliance.id).toHaveLength(3)

        const v1Subscriptions = await request('/v1/alliances/subscriptions', {
            user: owner
        })
        expect(v1Subscriptions.response.status).toBe(200)
        expect(v1Subscriptions.json?.alliances).toHaveLength(1)

        const v2List = await request('/v2/alliances', {
            user: owner
        })
        expect(v2List.response.status).toBe(200)
        expect(v2List.json?.alliances).toEqual([])

        const v1Id = createV1.json?.alliance.id as string
        const deleteV1 = await request(`/v1/alliances/${v1Id}`, {
            method: 'DELETE',
            user: owner
        })
        expect(deleteV1.response.status).toBe(204)

        const unsubscribeV1 = await request(`/v1/alliances/${v1Id}/subscribe`, {
            method: 'DELETE',
            user: owner
        })
        expect(unsubscribeV1.response.status).toBe(404)
    })
})
