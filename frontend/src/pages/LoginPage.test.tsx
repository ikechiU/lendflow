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

beforeEach(() => __resetForTests())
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
      user: { id: 2, email: 'officer@example.com', fullName: 'Sam Okafor', role: 'LOAN_OFFICER', approvalLimit: 10000 },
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
