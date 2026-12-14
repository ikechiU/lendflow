import createClient from 'openapi-fetch'
import { authFetch } from '@/auth/session'
import type { paths } from './schema'

/**
 * Typed client for the LendFlow API. Every call goes through authFetch, so it carries the access
 * token and recovers from an expired one by refreshing once.
 */
// The page's own origin: same requests as relative URLs in a browser, and parseable by Node's Request in tests.
const baseUrl = typeof location === 'undefined' ? '' : location.origin

export const api = createClient<paths>({ baseUrl, fetch: authFetch })
