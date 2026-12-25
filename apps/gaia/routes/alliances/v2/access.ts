import { Prisma } from '../../../generated/prisma/client.ts'
import type { Alliance, Team, Tx } from './data.ts'

export type ViewerAccess = {
    me: string
    myTeamIds: Set<string>
    ledTeamIds: Set<string>
    fullAllianceIds: Set<string>
    alliedTeamIds: Set<string>
}

export const loadViewerAccess = async (tx: Tx, me: string): Promise<ViewerAccess> => {
    const ledTeams = await tx.team.findMany({
        where: { leaderUuid: me },
        select: { id: true }
    })
    const ledTeamIds = new Set(ledTeams.map((team) => team.id))
    const memberships = await tx.teamMember.findMany({
        where: { playerUuid: me },
        select: { teamId: true }
    })
    const myTeamIds = new Set([...ledTeamIds, ...memberships.map((membership) => membership.teamId)])

    const allianceWhere: Prisma.AllianceV2WhereInput[] = [
        { ownerUuid: me },
        { members: { some: { playerUuid: me } } }
    ]
    if (myTeamIds.size > 0) {
        allianceWhere.push({ teams: { some: { teamId: { in: [...myTeamIds] } } } })
    }
    const fullAlliances = await tx.allianceV2.findMany({
        where: { OR: allianceWhere },
        select: { id: true, teams: { select: { teamId: true } } }
    })
    const fullAllianceIds = new Set(fullAlliances.map((alliance) => alliance.id))
    const alliedTeamIds = new Set(
        fullAlliances.flatMap((alliance) => alliance.teams.map((entry) => entry.teamId))
    )
    return { me, myTeamIds, ledTeamIds, fullAllianceIds, alliedTeamIds }
}

const isFullTeamView = (access: ViewerAccess, team: Team) =>
    access.myTeamIds.has(team.id) || access.alliedTeamIds.has(team.id)

export const canViewTeam = (access: ViewerAccess, team: Team) =>
    isFullTeamView(access, team)
    || team.playerInvites.some((invite) => invite.playerUuid === access.me)

export const teamViewFor = (access: ViewerAccess, team: Team): Team => {
    if (isFullTeamView(access, team)) {
        return team
    }
    return {
        ...team,
        members: [],
        playerInvites: team.playerInvites.filter((invite) => invite.playerUuid === access.me)
    }
}

export const canViewAlliance = (access: ViewerAccess, alliance: Alliance) =>
    access.fullAllianceIds.has(alliance.id)
    || alliance.playerInvites.some((invite) => invite.playerUuid === access.me)
    || alliance.teamInvites.some((invite) => access.ledTeamIds.has(invite.teamId))

export const allianceViewFor = (access: ViewerAccess, alliance: Alliance): Alliance => {
    if (access.fullAllianceIds.has(alliance.id)) {
        return alliance
    }
    return {
        ...alliance,
        members: [],
        teams: [],
        teamInvites: alliance.teamInvites.filter((invite) => access.ledTeamIds.has(invite.teamId)),
        playerInvites: alliance.playerInvites.filter((invite) => invite.playerUuid === access.me)
    }
}
