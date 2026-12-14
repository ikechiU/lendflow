import { useId, useRef, useState } from 'react'
import { CreditCard } from 'lucide-react'
import type { LoanDetail, RepaymentResult } from '@/api/types'
import { ApiError } from '@/auth/session'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { cardPayments, loans } from '@/loans/api'
import { day, money } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'

/**
 * Paying the loan off today: the quote, what it saves, and a way to pay it. The borrower pays by card;
 * staff record a payoff received another way.
 */
export function PayoffCard({ loan, onRecorded }: { loan: LoanDetail; onRecorded: (r: RepaymentResult) => void }) {
  // Re-quote whenever a payment lands or the business date moves.
  const load = useLoad(() => loans.payoff(loan.id), `${loan.id}:${loan.repayments.length}:${loan.businessDate}`)
  const q = load.data
  if (load.error || !q) return null
  const saving = q.interestWaived

  return (
    <Card className="space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">Pay off early</h2>
        <p className="text-sm text-muted-foreground">Settle the whole loan today and skip the interest still to come.</p>
      </div>
      <div>
        <p className="font-mono text-3xl font-semibold">{money(q.total)}</p>
        <p className="text-sm text-muted-foreground">to pay off on {day(q.asOf)}</p>
      </div>
      <dl className="space-y-1.5 text-sm">
        <Row term="Principal" value={money(q.principal)} />
        <Row term="Interest to date" value={money(q.interest)} />
        {q.fees > 0 && <Row term="Late fees" value={money(q.fees)} />}
        {saving > 0 && (
          <div className="flex justify-between gap-4 border-t pt-1.5 font-medium text-brand">
            <dt>Interest saved</dt>
            <dd className="font-mono">{money(saving)}</dd>
          </div>
        )}
      </dl>
      <p className="text-xs text-muted-foreground">
        Paying as scheduled would cost {money(q.scheduledRemaining)}. This figure is good for today; interest for the
        running period grows each day.
      </p>
      {q.canPayByCard && <PayoffByCard loanId={loan.id} total={q.total} />}
      {q.canRecord && <RecordPayoff loanId={loan.id} total={q.total} onRecorded={onRecorded} onStale={load.reload} />}
    </Card>
  )
}

function Row({ term, value }: { term: string; value: string }) {
  return (
    <div className="flex justify-between gap-4">
      <dt className="text-muted-foreground">{term}</dt>
      <dd className="font-mono">{value}</dd>
    </div>
  )
}

function PayoffByCard({ loanId, total }: { loanId: number; total: number }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function pay() {
    setBusy(true)
    setError(null)
    try {
      const session = await cardPayments.start(loanId, 'PAYOFF')
      window.location.assign(session.url)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t open the payment page. Try again.')
      setBusy(false)
    }
  }

  return (
    <div className="space-y-2">
      <Button variant="outline" className="w-full" disabled={busy} onClick={() => void pay()}>
        <CreditCard aria-hidden="true" />
        {busy ? 'Opening Stripe…' : `Pay off ${money(total)} by card`}
      </Button>
      {error && <Alert tone="error">{error}</Alert>}
    </div>
  )
}

function RecordPayoff({
  loanId,
  total,
  onRecorded,
  onStale,
}: {
  loanId: number
  total: number
  onRecorded: (r: RepaymentResult) => void
  onStale: () => void
}) {
  const id = useId()
  const key = useRef(crypto.randomUUID())
  const [open, setOpen] = useState(false)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit() {
    setBusy(true)
    setError(null)
    try {
      onRecorded(await loans.recordPayoff(loanId, { amount: total, note: note.trim() || undefined }, key.current))
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) {
        // The quote moved on (a payment landed, or the date changed): show the new figure.
        key.current = crypto.randomUUID()
        onStale()
      }
      setError(e instanceof ApiError ? e.message : 'Couldn’t reach the server. Try again; it won’t be recorded twice.')
    } finally {
      setBusy(false)
    }
  }

  if (!open) {
    return (
      <Button variant="outline" className="w-full" onClick={() => setOpen(true)}>
        Record a payoff
      </Button>
    )
  }
  return (
    <form
      className="space-y-3 border-t pt-4"
      noValidate
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
    >
      <p className="text-sm">
        Record <span className="font-mono font-medium">{money(total)}</span> received today. The loan closes and the
        remaining interest is waived.
      </p>
      <div className="space-y-1.5">
        <Label htmlFor={`${id}-note`}>Note</Label>
        <Textarea
          id={`${id}-note`}
          rows={2}
          maxLength={500}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Optional, e.g. bank transfer reference"
        />
      </div>
      <div className="flex gap-2">
        <Button type="submit" variant="brand" className="flex-1" disabled={busy}>
          {busy ? 'Recording…' : 'Record payoff'}
        </Button>
        <Button type="button" variant="outline" onClick={() => setOpen(false)} disabled={busy}>
          Cancel
        </Button>
      </div>
      {error && <Alert tone="error">{error}</Alert>}
    </form>
  )
}
