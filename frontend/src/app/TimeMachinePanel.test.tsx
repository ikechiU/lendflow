import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { routes } from '@/app/routes'
import { __resetForTests, getSession } from '@/auth/session'
import { setDemoClock } from '@/demo/clock'

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const admin = { id: 3, email: 'admin@example.com', fullName: 'Morgan Chen', role: 'ADMIN', approvalLimit: 100000, demo: true }
const today = { today: '2027-01-10', realToday: '2027-01-10', offsetDays: 0, nextResetAt: '2027-01-11T10:00:00Z' }
const run = {
  id: 9, businessDate: '2027-01-17', kind: 'MANUAL', startedBy: 'Morgan Chen', status: 'DONE', startedAt: '2027-01-10T12:00:00Z',
  finishedAt: '2027-01-10T12:00:01Z', loansChecked: 3, installmentsOverdue: 2, lateFees: 1, lateFeeTotal: 15.11, loansFailed: 0,
}

function pathOf(input: RequestInfo | URL) {
  return new URL(input instanceof Request ? input.url : String(input), 'http://localhost').pathname
}

beforeEach(() => {
  __resetForTests('signedOut')
  setDemoClock(null)
})
afterEach(() => vi.unstubAllGlobals())

async function signInAsAdmin(handler: (path: string, token: string | null) => Response | undefined) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const path = pathOf(input)
      if (path === '/api/v1/auth/demo-login') return json(200, { accessToken: 't', tokenType: 'Bearer', expiresIn: 900, user: admin })
      const token = input instanceof Request ? input.headers.get('Authorization') : null
      return handler(path, token) ?? json(200, [])
    }),
  )
  render(<RouterProvider router={createMemoryRouter(routes, { initialEntries: ['/login'] })} />)
  await userEvent.click(await screen.findByRole('button', { name: /Continue as Admin/ }))
  await screen.findByRole('heading', { name: 'Time machine' })
}

test('a jump moves the business date everywhere and reports what servicing did', async () => {
  let clock = today
  await signInAsAdmin((path) => {
    if (path === '/api/v1/demo/clock') return json(200, clock)
    if (path === '/api/v1/demo/time-machine') {
      clock = { ...today, today: '2027-01-17', offsetDays: 7 }
      return json(200, { clock, servicing: run })
    }
  })
  expect(screen.queryByText(/days ahead\) ·/)).not.toBeInTheDocument()

  await userEvent.click(screen.getByRole('button', { name: '+1 week' }))

  expect(await screen.findByText(/Moved to Jan 17, 2027\. Servicing: 2 newly overdue, 1 late fee \(\$15\.11\)/)).toBeInTheDocument()
  expect(screen.getByText(/Business date Jan 17, 2027 \(7 days ahead\)/)).toBeInTheDocument()
})

test('return to today asks first, then carries on as the new demo admin', async () => {
  let reset = false
  await signInAsAdmin((path, token) => {
    // After the reset the old admin is gone: the backend rejects their token, as it would for real.
    if (reset && token === 'Bearer t') {
      return new Response(null, { status: 401, headers: { 'WWW-Authenticate': 'Bearer error="invalid_token", error_description="user no longer exists"' } })
    }
    if (path === '/api/v1/demo/clock') return json(200, reset ? today : { ...today, offsetDays: 30, today: '2027-02-09' })
    if (path === '/api/v1/demo/reset') {
      reset = true
      return json(200, { accessToken: 't2', tokenType: 'Bearer', expiresIn: 900, user: { ...admin, id: 40 } })
    }
  })

  await userEvent.click(await screen.findByRole('button', { name: 'Return to today' }))
  expect(screen.getByText(/every registered account, is replaced/)).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: 'Return to today and reset' }))

  expect(await screen.findByText(/The demo was reset to today/)).toBeInTheDocument()
  expect(getSession()).toMatchObject({ status: 'signedIn', user: { id: 40 } })
  expect(screen.queryByText(/days ahead\) ·/)).not.toBeInTheDocument()
})
