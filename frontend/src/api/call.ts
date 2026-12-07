import { ApiError } from '@/auth/session'
import type { Problem } from './types'

type Result<T> = { data?: T; error?: unknown; response: Response }

/**
 * Unwraps an openapi-fetch result: the data, or an ApiError carrying the RFC 7807 problem.
 * The cast is where springdoc's all-optional response types meet the stricter types in ./types.
 */
export async function unwrap<R>(request: Promise<Result<unknown>>): Promise<R> {
  const { data, error, response } = await request
  if (!response.ok) {
    throw new ApiError(response.status, (error ?? { status: response.status }) as Problem)
  }
  return data as R
}
