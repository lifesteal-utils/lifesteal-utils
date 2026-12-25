import { Elysia } from 'elysia'
import { allianceRoutes } from './alliances.ts'
import { teamRoutes } from './teams.ts'

export const alliancesV2Router = new Elysia({ prefix: '/v2' })
    .use(teamRoutes)
    .use(allianceRoutes)
