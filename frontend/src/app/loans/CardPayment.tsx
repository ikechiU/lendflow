import { useEffect, useRef, useState } from 'react'
import { CircleCheck, CreditCard, Info, TriangleAlert } from 'lucide-react'
import { useSearchParams } from 'react-router'
import type { CheckoutStatus, LoanDetail } from '@/api/types'
import { ApiError } from '@/auth/session'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { cardPayments } from '@/loans/api'
import { day, money } from '@/lib/format'

/** How long the return page waits for Stripe's webhook before saying the payment will post shortly. */
const WAIT_MS = 10_000
const POLL_MS = 1_000
/** After that it keeps checking, less often, so the page updates when a late webhook lands. */
const KEEP_CHECKING_MS = 120_000
const SLOW_POLL_MS = 3_000

/**
 * The borrower pays everything owed on their next installment on Stripe Checkout. The payment is
 * recorded by Stripe's webhook, not by this page.
 */
export function PayByCard({ loan }: { loan: LoanDetail }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const next = loan.nextDue
  if (!next) return null

  async function pay() {
    setBusy(true)
    setError(null)
    try {
      const session = await cardPayments.start(loan.id)
      window.location.assign(session.url)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t open the payment page. Try again.')
      setBusy(false)
    }
  }

  return (
    <Card className="space-y-3 p-5">
      <h2 className="text-lg font-semibold">Pay by card</h2>
      <p className="text-sm text-muted-foreground">
        Payment {next.number}, due {day(next.dueDate)}
        {loan.daysPastDue > 0 ? ', including any late fee' : ''}. You pay on Stripe&rsquo;s secure page.
      </p>
      <Button variant="brand" className="w-full" disabled={busy} onClick={() => void pay()}>
        <CreditCard aria-hidden="true" />
        {busy ? 'Opening Stripe…' : `Pay ${money(next.amount)}`}
      </Button>
      <p className="text-xs text-muted-foreground">
        Test mode: use card 4242 4242 4242 4242, any future date and any CVC.
      </p>
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}

type Return = { kind: 'waiting' } | { kind: 'done'; status: CheckoutStatus } | { kind: 'slow' } | { kind: 'cancelled' }

/**
 * Shown when Stripe sends the borrower back. Waits up to 10 seconds for the webhook to record the
 * payment, reloading the loan when it has. After that it says the payment will post shortly rather
 * than failing, and keeps checking for two minutes so the page updates when the webhook lands.
 */
export function CheckoutReturn({ onPaid }: { onPaid: () => void }) {
  const [params, setParams] = useSearchParams()
  // Read once: the query string is cleared below, and polling must not stop when it is.
  const [{ outcome, sessionId }] = useState(() => ({ outcome: params.get('checkout'), sessionId: params.get('session_id') }))
  const [state, setState] = useState<Return | null>(() =>
    outcome === 'cancelled' ? { kind: 'cancelled' } : outcome === 'success' && sessionId ? { kind: 'waiting' } : null,
  )
  const onPaidRef = useRef(onPaid)
  useEffect(() => {
    onPaidRef.current = onPaid
  })

  // Drop the query string so a reload doesn't show this again.
  useEffect(() => {
    if (outcome) setParams({}, { replace: true })
  }, [outcome, setParams])


  useEffect(() => {
    if (outcome !== 'success' || !sessionId) return
    let live = true
    const started = Date.now()
    async function poll() {
      while (live && Date.now() - started < KEEP_CHECKING_MS) {
        try {
          const status = await cardPayments.status(sessionId!)
          if (!live) return
          if (status.status !== 'OPEN') {
            setState({ kind: 'done', status })
            if (status.status === 'PAID') onPaidRef.current()
            return
          }
        } catch {
          // Keep waiting: a missing session or a blip shouldn't turn a paid payment into an error.
        }
        const slow = Date.now() - started >= WAIT_MS
        // Stripe's webhook can take longer than a borrower should wait; say so, but keep checking.
        if (slow) setState((s) => (s?.kind === 'waiting' ? { kind: 'slow' } : s))
        await new Promise((r) => setTimeout(r, slow ? SLOW_POLL_MS : POLL_MS))
      }
      if (live) setState((s) => (s?.kind === 'waiting' ? { kind: 'slow' } : s))
    }
    void poll()
    return () => {
      live = false
    }
  }, [outcome, sessionId])

  if (!state) return null
  if (state.kind === 'cancelled') {
    return (
      <Alert tone="info" className="flex items-start gap-2">
        <Info className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
        Payment cancelled. Nothing was charged.
      </Alert>
    )
  }
  if (state.kind === 'waiting') {
    return (
      <Alert tone="info" className="flex items-start gap-2" aria-busy="true">
        <Info className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
        Confirming your payment with Stripe…
      </Alert>
    )
  }
  if (state.kind === 'slow') {
    return (
      <Alert tone="info" className="flex items-start gap-2">
        <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
        Payment received, posting shortly. This page will update when it does.
      </Alert>
    )
  }
  const { status } = state
  if (status.status === 'PAID') {
    return (
      <Alert tone="info" className="flex items-start gap-2">
        <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
        {status.purpose === 'PAYOFF'
          ? `Paid off ${money(status.amount)} by card. The loan is closed. Thank you.`
          : `Paid ${money(status.amount)} by card for payment ${status.installmentNumber}. Thank you.`}
      </Alert>
    )
  }
  return (
    <Alert tone={status.status === 'EXPIRED' ? 'info' : 'warning'} className="flex items-start gap-2">
      <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
      {status.status === 'FAILED'
        ? 'The payment failed and nothing was charged. Try again or use another card.'
        : status.status === 'EXPIRED'
          ? 'The payment page expired before you paid. Nothing was charged.'
          : 'We received your payment but couldn’t apply it to this loan. We’ll refund it.'}
    </Alert>
  )
}
