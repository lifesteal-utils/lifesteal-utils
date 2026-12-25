import { resolveUsernames } from '../../../services/uuidResolver.ts'
import type { AuthenticatedUser } from '../../imperium/auth.ts'
import { fail } from './errors.ts'

const PLAYER_NAME_MAX_LENGTH = 32
export const INVALID_PLAYER = 'Player must be a valid UUID or username'

export const normalizeUuid = (value: string) => {
    const compact = value.trim().replace(/-/g, '').toLowerCase()
    return /^[0-9a-f]{32}$/.test(compact) ? compact : null
}

export const userUuid = (user: unknown) => {
    const { uuid } = user as AuthenticatedUser
    return normalizeUuid(uuid) ?? uuid.trim().toLowerCase()
}

const lookup = async (names: string[]) => {
    try {
        return (await resolveUsernames(names)).resolved
    } catch (error) {
        console.error('Username resolution failed', error)
        return fail(503, 'Player lookup is temporarily unavailable')
    }
}

export const resolvePlayers = async (inputs: string[]) => {
    const parsed = inputs.map((input) => {
        const text = input.trim()
        const uuid = normalizeUuid(text)
        const username = !uuid && text && text.length <= PLAYER_NAME_MAX_LENGTH ? text : null
        return { uuid, username }
    })
    const names = parsed.flatMap((entry) => (entry.username ? [entry.username] : []))
    const resolved = names.length > 0 ? await lookup(names) : null

    return parsed.map(({ uuid, username }) => {
        if (uuid) return { uuid, name: '' }
        const profile = username ? resolved?.get(username.toLowerCase()) : undefined
        const found = profile ? normalizeUuid(profile.uuid) : null
        return { uuid: found, name: found ? (profile?.name ?? username ?? '') : '' }
    })
}

type PlayerBody = Partial<Record<
    'playerUuid' | 'newLeaderUuid' | 'player' | 'playerName' | 'username' | 'name', string
>>

export const resolveTarget = async (body: PlayerBody) => {
    const input = body.playerUuid ?? body.newLeaderUuid ?? body.player
        ?? body.playerName ?? body.username ?? body.name
    if (!input?.trim()) return fail(400, INVALID_PLAYER)
    const [target] = await resolvePlayers([input])
    return target?.uuid ?? fail(404, 'Player not found')
}
