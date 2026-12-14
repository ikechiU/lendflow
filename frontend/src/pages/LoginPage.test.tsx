import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { __resetForTests } from '@/auth/session'
import { routes } from '@/app/routes'
import { safeNext } from '@/auth/safeNext'

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function renderAt(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  render(<RouterProvider router={router} />)
  return router
}

beforeEach(() => __resetForTests('signedOut'))
afterEach(() => vi.unstubAllGlobals())

test('shows the three demo logins first', async () => {
  renderAt('/login')
  const buttons = await screen.findAllByRole('button', { name: /^Continue as/ })
  expect(buttons.map((b) => b.textContent)).toEqual([
    expect.stringContaining('Continue as Borrower'),
    expect.stringContaining('Continue as Loan Officer'),
    expect.stringContaining('Continue as Admin'),
  ])
})

test('a demo button signs in as that role and opens the app', async () => {
  const fetchMock = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
    expect(JSON.parse(String(init?.body))).toEqual({ role: 'LOAN_OFFICER' })
    return json(200, {
      accessToken: 't',
      tokenType: 'Bearer',
      expiresIn: 900,
      user: { id: 2, email: 'officer@example.com', fullName: 'Sam Okafor', role: 'LOAN_OFFICER', approvalLimit: 10000, demo: true },
    })
  })
  vi.stubGlobal('fetch', fetchMock)
  const router = renderAt('/login')

  await userEvent.click(await screen.findByRole('button', { name: /Continue as Loan Officer/ }))

  expect(await screen.findByRole('heading', { name: 'Welcome, Sam' })).toBeInTheDocument()
  expect(router.state.location.pathname).toBe('/app')
  expect(screen.getByText('$10,000.00')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Loan Officer', pressed: true })).toBeInTheDocument()
})

test('waits for the session check before showing any sign-in buttons', () => {
  __resetForTests('loading')
  renderAt('/login')
  expect(screen.queryByRole('button', { name: /^Continue as/ })).not.toBeInTheDocument()
})

test('switching role uses the switch endpoint and leaves a record the borrower cannot see', async () => {
  const officer = { id: 2, email: 'officer@example.com', fullName: 'Sam Okafor', role: 'LOAN_OFFICER', approvalLimit: 10000, demo: true }
  const borrower = { id: 1, email: 'borrower@example.com', fullName: 'Jordan Avery', role: 'BORROWER', approvalLimit: 0, demo: true }
  const paths: string[] = []
  vi.stubGlobal(
    'fetch',
    vi.fn(async (input: RequestInfo | URL) => {
      const path = new URL(input instanceof Request ? input.url : String(input), 'http://localhost').pathname
      paths.push(path)
      if (path === '/api/v1/auth/demo-login') return json(200, { accessToken: 't1', tokenType: 'Bearer', expiresIn: 900, user: officer })
      if (path === '/api/v1/demo/switch') return json(200, { accessToken: 't2', tokenType: 'Bearer', expiresIn: 900, user: borrower })
      return json(404, { title: 'Not found' })
    }),
  )
  const router = renderAt('/login?next=%2Fapp%2Floans%2F3')
  await userEvent.click(await screen.findByRole('button', { name: /Continue as Loan Officer/ }))
  await screen.findByRole('button', { name: 'Loan Officer', pressed: true })
  expect(router.state.location.pathname).toBe('/app/loans/3')

  await userEvent.click(screen.getByRole('button', { name: 'Borrower' }))

  await screen.findByRole('button', { name: 'Borrower', pressed: true })
  expect(router.state.location.pathname).toBe('/app/loans')
  expect(paths).toContain('/api/v1/demo/switch')
})

test('a registered user gets no role switcher', async () => {
  vi.stubGlobal(
    'fetch',
    vi.fn(async () =>
      json(200, {
        accessToken: 't',
        tokenType: 'Bearer',
        expiresIn: 900,
        user: { id: 9, email: 'jamie@example.org', fullName: 'Jamie Rivera', role: 'BORROWER', approvalLimit: 0, demo: false },
      }),
    ),
  )
  renderAt('/login')
  await userEvent.type(await screen.findByLabelText('Email'), 'jamie@example.org')
  await userEvent.type(screen.getByLabelText('Password'), 'correct horse battery')
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))

  expect(await screen.findByText('Sign out to try the demo roles.')).toBeInTheDocument()
  expect(screen.queryByRole('group', { name: 'View as' })).not.toBeInTheDocument()
})

test('wrong password shows the server message', async () => {
  vi.stubGlobal('fetch', vi.fn(async () => json(401, { title: 'Sign-in failed', detail: 'Email or password is incorrect.' })))
  renderAt('/login')
  await userEvent.type(await screen.findByLabelText('Email'), 'jamie@example.org')
  await userEvent.type(screen.getByLabelText('Password'), 'wrong-password')
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Email or password is incorrect.')
})

test('validates the form before sending anything', async () => {
  const fetchMock = vi.fn()
  vi.stubGlobal('fetch', fetchMock)
  renderAt('/login')
  await userEvent.click(await screen.findByRole('button', { name: 'Sign in' }))
  expect(await screen.findByText('Enter a valid email address.')).toBeInTheDocument()
  expect(fetchMock).not.toHaveBeenCalled()
})

test('only follows same-site paths after sign-in', () => {
  expect(safeNext('/app/loans/7')).toBe('/app/loans/7')
  expect(safeNext('https://evil.example')).toBe('/app')
  expect(safeNext('//evil.example')).toBe('/app')
  expect(safeNext(null)).toBe('/app')
})
