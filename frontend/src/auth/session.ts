import type { AuthResponse, Me, Problem, Role } from '@/api/types'

/**
 * Browser session, framework-agnostic.
 *
 * - The access token lives in memory only (never localStorage). A page load starts signed out
 *   and asks /auth/refresh, which uses the HttpOnly refresh cookie.
 * - Refreshes are single-flight within a tab and serialized across tabs with the Web Locks API:
 *   the refresh cookie rotates on every use, so two tabs refreshing at once would look like token
 *   reuse to the backend and revoke the session. With the lock, the second tab sends the new cookie.
 * - Tabs share sign-in, role switches and sign-out over a BroadcastChannel.
 */

export type SessionStatus = 'loading' | 'signedOut' | 'signedIn' | 'demoReset'

export type SessionState = {
  status: SessionStatus
  user: Me | null
  /** When the state last changed (ms), so a tab can tell another tab refreshed while it waited. */
  updatedAt: number
}

/** The backend marks tokens of users deleted by a demo reset with this description. */
export const USER_GONE = 'user no longer exists'

const LOCK_NAME = 'lendflow-auth-refresh'
const CHANNEL_NAME = 'lendflow-auth'
/** Refresh this long before the access token expires. */
const REFRESH_MARGIN_MS = 60_000

type Message = { type: 'session'; accessToken: string; expiresIn: number; user: Me } | { type: 'signedOut' }

let state: SessionState = { status: 'loading', user: null, updatedAt: 0 }
let accessToken: string | null = null
let refreshTimer: ReturnType<typeof setTimeout> | undefined
let inflight: Promise<boolean> | null = null
const listeners = new Set<() => void>()
const channel: BroadcastChannel | null = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel(CHANNEL_NAME)

channel?.addEventListener('message', (event: MessageEvent<Message>) => {
  const message = event.data
  if (message.type === 'session') {
    adopt(message.accessToken, message.expiresIn, message.user)
  } else if (message.type === 'signedOut') {
    clear('signedOut')
  }
})

// ---- store (for useSyncExternalStore) ---------------------------------------------------------

export function getSession(): SessionState {
  return state
}

export function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

function setState(next: Omit<SessionState, 'updatedAt'>) {
  state = { ...next, updatedAt: Date.now() }
  listeners.forEach((l) => l())
}

function adopt(token: string, expiresIn: number, user: Me) {
  accessToken = token
  clearTimeout(refreshTimer)
  const delay = Math.max(expiresIn * 1000 - REFRESH_MARGIN_MS, 5_000)
  refreshTimer = setTimeout(() => void refresh(), delay)
  setState({ status: 'signedIn', user })
}

function clear(status: 'signedOut' | 'demoReset') {
  accessToken = null
  clearTimeout(refreshTimer)
  setState({ status, user: null })
}

/** Stores a successful sign-in or refresh and tells the other tabs. */
export function applyAuthResponse(response: AuthResponse) {
  adopt(response.accessToken, response.expiresIn, response.user)
  channel?.postMessage({ type: 'session', accessToken: response.accessToken, expiresIn: response.expiresIn, user: response.user } satisfies Message)
}

// ---- requests ----------------------------------------------------------------------------------

export class ApiError extends Error {
  readonly status: number
  readonly problem: Problem

  constructor(status: number, problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed (${status})`)
    this.status = status
    this.problem = problem
  }
}

async function readProblem(response: Response): Promise<Problem> {
  try {
    return (await response.json()) as Problem
  } catch {
    return { status: response.status }
  }
}

/** POST JSON to a public auth endpoint and return the parsed body, or throw ApiError. */
async function postJson<T>(path: string, body?: unknown): Promise<T> {
  const response = await fetch(path, {
    method: 'POST',
    credentials: 'same-origin',
    headers: body === undefined ? undefined : { 'Content-Type': 'application/json' },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  if (!response.ok) {
    throw new ApiError(response.status, await readProblem(response))
  }
  return (response.status === 204 ? undefined : await response.json()) as T
}

/**
 * Exchanges the refresh cookie for a new access token. Resolves to true when signed in afterwards.
 * Concurrent callers in this tab share one request; other tabs wait on the same Web Lock.
 */
export function refresh(): Promise<boolean> {
  if (!inflight) {
    const requestedAt = Date.now()
    inflight = withLock(() => doRefresh(requestedAt)).finally(() => {
      inflight = null
    })
  }
  return inflight
}

async function doRefresh(requestedAt: number): Promise<boolean> {
  // Another tab refreshed while we waited for the lock, and broadcast its token: use that.
  if (state.status === 'signedIn' && state.updatedAt > requestedAt) {
    return true
  }
  try {
    applyAuthResponse(await postJson<AuthResponse>('/api/v1/auth/refresh'))
    return true
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      clear('signedOut')
      return false
    }
    throw error
  }
}

function withLock<T>(task: () => Promise<T>): Promise<T> {
  const locks = typeof navigator === 'undefined' ? undefined : navigator.locks
  return locks ? locks.request(LOCK_NAME, task) : task()
}

/**
 * fetch for protected API calls: adds the bearer token, and on a 401 refreshes once and retries.
 * A 401 for a user deleted by a demo reset switches to the "demo was reset" state instead.
 */
export async function authFetch(input: RequestInfo | URL, init?: RequestInit): Promise<Response> {
  // Resolve relative paths against the page, as a browser would (Node's Request cannot on its own).
  const url = typeof input === 'string' && typeof location !== 'undefined' ? new URL(input, location.href) : input
  const request = new Request(url, init)
  const retry = request.clone()
  const response = await fetch(withBearer(request))
  if (response.status !== 401) {
    return response
  }
  if ((response.headers.get('WWW-Authenticate') ?? '').includes(USER_GONE)) {
    clear('demoReset')
    channel?.postMessage({ type: 'signedOut' } satisfies Message)
    return response
  }
  if (!(await refresh())) {
    return response
  }
  return fetch(withBearer(retry))
}

function withBearer(request: Request): Request {
  if (!accessToken) {
    return request
  }
  const headers = new Headers(request.headers)
  headers.set('Authorization', `Bearer ${accessToken}`)
  return new Request(request, { headers })
}

// ---- sign-in actions ---------------------------------------------------------------------------

export async function login(body: { email: string; password: string }): Promise<Me> {
  const response = await postJson<AuthResponse>('/api/v1/auth/login', body)
  applyAuthResponse(response)
  return response.user
}

export async function register(body: {
  email: string
  password: string
  fullName: string
  website: string
  formElapsedMs: number
}): Promise<Me> {
  const response = await postJson<AuthResponse>('/api/v1/auth/register', body)
  applyAuthResponse(response)
  return response.user
}

/** One-click demo sign-in from the sign-in page or the "demo was reset" screen. */
export async function demoLogin(role: Role): Promise<Me> {
  const response = await postJson<AuthResponse>('/api/v1/auth/demo-login', { role })
  applyAuthResponse(response)
  return response.user
}

/**
 * The demo banner's role switcher: a signed-in demo account asks for another demo account. It has its
 * own, looser rate limit than demoLogin, so clicking through the roles doesn't run out.
 *
 * Returns the response without applying it, so the caller can move to a page the new role can see
 * in the same tick as it calls applyAuthResponse (otherwise the new role renders the old page first).
 */
export async function requestDemoSwitch(role: Role): Promise<AuthResponse> {
  const response = await authFetch('/api/v1/demo/switch', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role }),
  })
  if (!response.ok) {
    throw new ApiError(response.status, await readProblem(response))
  }
  return (await response.json()) as AuthResponse
}

export async function logout(): Promise<void> {
  try {
    await postJson<void>('/api/v1/auth/logout')
  } finally {
    clear('signedOut')
    channel?.postMessage({ type: 'signedOut' } satisfies Message)
  }
}

/** Called once on page load: resumes the session from the refresh cookie, if there is one. */
export async function restoreSession(): Promise<void> {
  try {
    await refresh()
  } catch {
    clear('signedOut')
  }
}

/** Test-only: reset module state between tests. */
export function __resetForTests(status: SessionStatus = 'loading') {
  accessToken = null
  inflight = null
  clearTimeout(refreshTimer)
  state = { status, user: null, updatedAt: 0 }
}
