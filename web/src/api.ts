import type { components } from './api.gen'

// API types come from api.gen.ts (`npm run api:types` after the backend rewrites openapi.json; docs/local-dev.md).
// Where the API sends null and the generated type doesn't say so, the type is narrowed here.

export type Me = Omit<components['schemas']['MeControllerMe'], 'issuer'> & { issuer: string | null }

export class ApiError extends Error {
  status: number
  /** The problem detail's `code`, when the API gave one: branch on this, never on the message. */
  code: string | undefined
  constructor(status: number, message: string, code?: string) {
    super(message)
    this.status = status
    this.code = code
  }
}

export const UNREACHABLE = "Couldn't reach dementiaHelper. Check your connection and try again."

/**
 * A fetch that never reached the server (offline, blocked, dropped) rejects with the browser's own
 * TypeError, e.g. "Failed to fetch"; people see `message` instead.
 */
export async function reach(request: () => Promise<Response>, message: string): Promise<Response> {
  try {
    return await request()
  } catch (e) {
    if (e instanceof TypeError) throw new Error(message, { cause: e })
    throw e
  }
}

/** An ApiError from a failed response: the problem detail's text and `code` when the body is one, else the fallback. */
export async function problemError(response: Response, fallback: string): Promise<ApiError> {
  let detail = fallback
  let code: string | undefined
  try {
    const problem = await response.json()
    detail = problem.detail ?? problem.title ?? fallback
    code = typeof problem.code === 'string' ? problem.code : undefined
  } catch {
    // not JSON
  }
  return new ApiError(response.status, detail, code)
}

export async function readBody<T>(response: Response): Promise<T> {
  const text = await response.text()
  return (text ? JSON.parse(text) : undefined) as T
}
