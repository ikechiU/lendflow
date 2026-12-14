import type { AuthResponse } from '@/api/types'
import { __resetForTests, authFetch, demoLogin, getSession, logout, refresh, restoreSession, USER_GONE } from './session'

const user = { id: 2, email: 'officer@example.com', fullName: 'Sam Okafor', role: 'LOAN_OFFICER', approvalLimit: 10000, demo: true } as const

function authBody(token: string): AuthResponse {
  return { accessToken: token, tokenType: 'Bearer', expiresIn: 900, user: { ...user } }
}

function json(status: number, body: unknown, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json', ...headers } })
}

/** Routes fetch calls by path; records every call. */
function mockFetch(handler: (path: string, request: Request) => Response | Promise<Response>) {
  const calls: Request[] = []
  const fn = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const request = input instanceof Request ? input : new Request(new URL(String(input), 'http://localhost'), init)
    calls.push(request)
    return handler(new URL(request.url).pathname, request)
  })
  vi.stubGlobal('fetch', fn)
  return calls
}

beforeEach(() => {
  __resetForTests()
  vi.useRealTimers()
})

afterEach(() => {
  vi.unstubAllGlobals()
})

test('restoreSession signs in from the refresh cookie', async () => {
  mockFetch(() => json(200, authBody('t1')))
  await restoreSession()
  expect(getSession()).toMatchObject({ status: 'signedIn', user: { role: 'LOAN_OFFICER' } })
})

test('restoreSession without a cookie ends signed out', async () => {
  mockFetch(() => json(401, { title: 'Not signed in' }))
  await restoreSession()
  expect(getSession().status).toBe('signedOut')
})

test('concurrent refreshes in one tab share a single request', async () => {
  const calls = mockFetch(() => json(200, authBody('t1')))
  const results = await Promise.all([refresh(), refresh(), refresh()])
  expect(results).toEqual([true, true, true])
  expect(calls).toHaveLength(1)
})

test('authFetch sends the access token as a bearer header', async () => {
  const calls = mockFetch((path) => (path === '/api/v1/auth/demo-login' ? json(200, authBody('token-abc')) : json(200, {})))
  await demoLogin('LOAN_OFFICER')
  await authFetch('/api/v1/me')
  expect(calls.at(-1)?.headers.get('Authorization')).toBe('Bearer token-abc')
})

test('authFetch refreshes once on 401 and retries with the new token', async () => {
  let meCalls = 0
  const calls = mockFetch((path, request) => {
    if (path === '/api/v1/auth/demo-login') return json(200, authBody('old'))
    if (path === '/api/v1/auth/refresh') return json(200, authBody('new'))
    meCalls++
    return request.headers.get('Authorization') === 'Bearer new' ? json(200, user) : json(401, {})
  })
  await demoLogin('LOAN_OFFICER')
  const response = await authFetch('/api/v1/me')
  expect(response.status).toBe(200)
  expect(meCalls).toBe(2)
  expect(calls.filter((c) => new URL(c.url).pathname === '/api/v1/auth/refresh')).toHaveLength(1)
})

test('authFetch signs out when the refresh also fails', async () => {
  mockFetch((path) => (path === '/api/v1/auth/demo-login' ? json(200, authBody('old')) : json(401, {})))
  await demoLogin('BORROWER')
  const response = await authFetch('/api/v1/me')
  expect(response.status).toBe(401)
  expect(getSession().status).toBe('signedOut')
})

test('a token for a user wiped by a demo reset shows the reset screen, without refreshing', async () => {
  const calls = mockFetch((path) =>
    path === '/api/v1/auth/demo-login'
      ? json(200, authBody('t'))
      : json(401, {}, { 'WWW-Authenticate': `Bearer error="invalid_token", error_description="${USER_GONE}"` }),
  )
  await demoLogin('ADMIN')
  await authFetch('/api/v1/me')
  expect(getSession().status).toBe('demoReset')
  expect(calls.some((c) => new URL(c.url).pathname === '/api/v1/auth/refresh')).toBe(false)
})

test('logout clears the session even if the request fails', async () => {
  mockFetch((path) => (path === '/api/v1/auth/demo-login' ? json(200, authBody('t')) : json(500, {})))
  await demoLogin('BORROWER')
  await expect(logout()).rejects.toThrow()
  expect(getSession().status).toBe('signedOut')
})
