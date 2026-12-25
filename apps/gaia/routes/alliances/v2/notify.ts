import { db } from '../../../services/db.ts'
import { gatewayHub } from '../../gateway.ts'
import type { Alliance, Team } from './data.ts'

type TeamMembers = {
    leaderUuid: string
    members: { playerUuid: string }[]
}

type TeamPeople = TeamMembers & {
    playerInvites: { playerUuid: string }[]
}

export const teamMemberPeople = (team: TeamMembers) => [
    team.leaderUuid,
    ...team.members.map((member) => member.playerUuid)
]

export const teamPeople = (team: TeamPeople) => [
    ...teamMemberPeople(team),
    ...team.playerInvites.map((invite) => invite.playerUuid)
]

const send = (uuids: string[], type: string, data: Record<string, unknown>) => {
    for (const uuid of new Set(uuids)) {
        try {
            gatewayHub.notifyUser(uuid, { type, data })
        } catch (error) {
            console.error('Notification failed', error)
        }
    }
}

export const notifyTeam = (team: Team, event: 'updated' | 'deleted', extra: string[] = []) =>
    send([...teamPeople(team), ...extra], `alliance_v2.team.${event}`, {
        teamId: team.id,
        teamName: team.name
    })

export const notifyAlliance = async (
    alliance: Alliance,
    event: 'updated' | 'deleted',
    extra: { uuids?: string[]; teamIds?: string[]; teamMemberIds?: string[] } = {}
) => {
    try {
        const direct = [
            alliance.ownerUuid,
            ...alliance.members.map((member) => member.playerUuid),
            ...alliance.playerInvites.map((invite) => invite.playerUuid),
            ...(extra.uuids ?? [])
        ]
        const memberTeamIds = new Set(alliance.teams.map((entry) => entry.teamId))
        const allMemberTeamIds = new Set([...memberTeamIds, ...(extra.teamMemberIds ?? [])])
        const teamIds = [
            ...allMemberTeamIds,
            ...alliance.teamInvites.map((invite) => invite.teamId),
            ...(extra.teamIds ?? [])
        ]
        const type = `alliance_v2.alliance.${event}`
        const data = { allianceId: alliance.id, allianceName: alliance.name }
        let fromTeams: string[] = []
        try {
            const teams = await db.team.findMany({
                where: { id: { in: teamIds } },
                select: {
                    id: true,
                    leaderUuid: true,
                    members: { select: { playerUuid: true } }
                }
            })
            fromTeams = teams.flatMap((team) =>
                allMemberTeamIds.has(team.id) ? teamMemberPeople(team) : [team.leaderUuid]
            )
        } finally {
            send([...direct, ...fromTeams], type, data)
        }
    } catch (error) {
        console.error('Alliance notification failed', error)
    }
}
