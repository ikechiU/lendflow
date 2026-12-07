import createClient from 'openapi-fetch'
import { authFetch } from '@/auth/session'
import type { paths } from './schema'

/**
 * Typed client for the LendFlow API. Every call goes through authFetch, so it carries the access
 * token and recovers from an expired one by refreshing once.
 */
export const api = createClient<paths>({ baseUrl: '', fetch: authFetch })
