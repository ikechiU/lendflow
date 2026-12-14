import { act, render, screen } from '@testing-library/react'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { CheckoutReturn } from './CardPayment'

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const paid = { sessionId: 'cs_1', loanId: 5, status: 'PAID', amount: 317.29, installmentNumber: 2, problem: null }

function renderAt(url: string, onPaid = vi.fn()) {
  const router = createMemoryRouter([{ path: '/app/loans/:id', element: <CheckoutReturn onPaid={onPaid} /> }], {
    initialEntries: [url],
  })
  render(<RouterProvider router={router} />)
  return { router, onPaid }
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

test('waits for the webhook, then confirms the payment and reloads the loan', async () => {
  let calls = 0
  vi.stubGlobal('fetch', vi.fn(async () => json(200, ++calls < 3 ? { ...paid, status: 'OPEN' } : paid)))
  const { router, onPaid } = renderAt('/app/loans/5?checkout=success&session_id=cs_1')

  expect(screen.getByText('Confirming your payment with Stripe…')).toBeInTheDocument()
  expect(await screen.findByText('Paid $317.29 by card for payment 2. Thank you.')).toBeInTheDocument()
  expect(onPaid).toHaveBeenCalledOnce()
  expect(router.state.location.search).toBe('')
})

test('says the payment will post shortly when the webhook is slow, then updates when it lands', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  let webhookArrived = false
  vi.stubGlobal('fetch', vi.fn(async () => json(200, webhookArrived ? paid : { ...paid, status: 'OPEN' })))
  const { onPaid } = renderAt('/app/loans/5?checkout=success&session_id=cs_1')

  await act(async () => {
    await vi.advanceTimersByTimeAsync(11_000)
  })
  expect(screen.getByText(/Payment received, posting shortly/)).toBeInTheDocument()
  expect(onPaid).not.toHaveBeenCalled()

  webhookArrived = true
  await act(async () => {
    await vi.advanceTimersByTimeAsync(4_000)
  })
  expect(screen.getByText('Paid $317.29 by card for payment 2. Thank you.')).toBeInTheDocument()
  expect(onPaid).toHaveBeenCalledOnce()
})

test('stops checking after two minutes', async () => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  const fetch = vi.fn(async () => json(200, { ...paid, status: 'OPEN' }))
  vi.stubGlobal('fetch', fetch)
  renderAt('/app/loans/5?checkout=success&session_id=cs_1')

  await act(async () => {
    await vi.advanceTimersByTimeAsync(125_000)
  })
  const calls = fetch.mock.calls.length
  await act(async () => {
    await vi.advanceTimersByTimeAsync(30_000)
  })
  expect(fetch.mock.calls.length).toBe(calls)
  expect(screen.getByText(/Payment received, posting shortly/)).toBeInTheDocument()
})

test('a cancelled checkout says nothing was charged', () => {
  vi.stubGlobal('fetch', vi.fn())
  renderAt('/app/loans/5?checkout=cancelled')
  expect(screen.getByText('Payment cancelled. Nothing was charged.')).toBeInTheDocument()
})
