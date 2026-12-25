import { randomInt } from 'crypto'
import { Prisma } from '../../../generated/prisma/client.ts'
import { db } from '../../../services/db.ts'
import { ApiError, fail } from './errors.ts'

const ID_ALPHABET = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789'
export const ID_LENGTH = 3
const MAX_ID_ATTEMPTS = 25
const MAX_TX_ATTEMPTS = 5

const byJoined = [{ joinedAt: 'asc' as const }, { id: 'asc' as const }]
const byInvited = [{ invitedAt: 'asc' as const }, { id: 'asc' as const }]

export const teamInclude = {
    members: { orderBy: byJoined },
    playerInvites: { orderBy: byInvited }
} satisfies Prisma.TeamInclude

export const allianceInclude = {
    members: { orderBy: byJoined },
    teams: { orderBy: [{ addedAt: 'asc' as const }, { id: 'asc' as const }] },
    teamInvites: { orderBy: byInvited },
    playerInvites: { orderBy: byInvited }
} satisfies Prisma.AllianceV2Include

export type Team = Prisma.TeamGetPayload<{ include: typeof teamInclude }>
export type Alliance = Prisma.AllianceV2GetPayload<{ include: typeof allianceInclude }>
export type Tx = Prisma.TransactionClient

export const findTeam = async (tx: Tx, id: string): Promise<Team> =>
    (await tx.team.findUnique({ where: { id }, include: teamInclude })) ?? fail(404, 'Team not found')

export const findAlliance = async (tx: Tx, id: string): Promise<Alliance> =>
    (await tx.allianceV2.findUnique({ where: { id }, include: allianceInclude })) ?? fail(404, 'Alliance not found')

const isRetryable = (error: unknown) =>
    error instanceof Prisma.PrismaClientKnownRequestError && ['P2034', 'P2002', 'P2025'].includes(error.code)

export const serializable = async <T>(work: (tx: Tx) => Promise<T>): Promise<T> => {
    for (let attempt = 1; ; attempt++) {
        try {
            return await db.$transaction(work, {
                isolationLevel: Prisma.TransactionIsolationLevel.Serializable
            })
        } catch (error) {
            if (!isRetryable(error)) throw error
            if (attempt >= MAX_TX_ATTEMPTS) {
                console.error('Transaction retries exhausted', error)
                throw new ApiError(409, 'The request conflicted with another change, please retry')
            }
            await new Promise((resolve) => setTimeout(resolve, attempt * 10 + randomInt(20)))
        }
    }
}

export const mutateTeam = (id: string, apply: (tx: Tx, team: Team) => Promise<unknown>) =>
    serializable(async (tx) => {
        await apply(tx, await findTeam(tx, id))
        return tx.team.update({ where: { id }, data: { updatedAt: new Date() }, include: teamInclude })
    })

export const mutateAlliance = (id: string, apply: (tx: Tx, alliance: Alliance) => Promise<unknown>) =>
    serializable(async (tx) => {
        await apply(tx, await findAlliance(tx, id))
        return tx.allianceV2.update({ where: { id }, data: { updatedAt: new Date() }, include: allianceInclude })
    })

export const freeId = async (tx: Tx) => {
    for (let attempt = 0; attempt < MAX_ID_ATTEMPTS; attempt++) {
        const id = Array.from({ length: ID_LENGTH }, () => ID_ALPHABET[randomInt(ID_ALPHABET.length)]).join('')
        const team = await tx.team.findUnique({ where: { id }, select: { id: true } })
        const alliance = await tx.allianceV2.findUnique({ where: { id }, select: { id: true } })
        if (!team && !alliance) return id
    }
    throw new Error('Failed to generate unique team/alliance id')
}
