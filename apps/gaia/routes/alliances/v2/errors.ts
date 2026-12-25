export class ApiError extends Error {
    constructor(readonly code: 400 | 403 | 404 | 409 | 503, message: string) {
        super(message)
    }
}

export const fail = (code: ApiError['code'], message: string): never => {
    throw new ApiError(code, message)
}

type ErrorContext = { code: unknown; error: unknown; set: { status?: number | string } }

export const handleError = ({ code, error, set }: ErrorContext) => {
    if (error instanceof ApiError) {
        set.status = error.code
        return { success: false as const, error: error.message }
    }
    if (code === 'VALIDATION' && (error as { type?: string }).type !== 'response') {
        set.status = 400
        return { success: false as const, error: 'Invalid request payload' }
    }
}
