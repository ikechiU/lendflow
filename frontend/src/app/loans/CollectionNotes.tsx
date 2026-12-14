import { useId, useState } from 'react'
import type { CollectionNote, CollectionOutcome, LoanDetail, PromiseToPay } from '@/api/types'
import { ApiError } from '@/auth/session'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Select } from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import { collections } from '@/collections/api'
import { OUTCOME_LABELS, PROMISE_LABELS } from '@/collections/labels'
import { day, money } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'

const OUTCOMES = Object.keys(OUTCOME_LABELS) as CollectionOutcome[]

/** Staff: contacts with the borrower about late payments, and promises to pay. */
export function CollectionNotes({ loan }: { loan: LoanDetail }) {
  const load = useLoad(() => collections.notes(loan.id), `${loan.id}:notes:${loan.repayments.length}:${loan.businessDate}`)
  const notes = load.data ?? []
  const canAdd = loan.status === 'ACTIVE'
  if (!canAdd && notes.length === 0) return null

  return (
    <Card className="space-y-4 p-5">
      <h2 className="text-lg font-semibold">Collections</h2>
      {canAdd && <AddNote loan={loan} onAdded={load.reload} />}
      {load.error ? <Alert tone="error">Couldn’t load the contact log.</Alert> : null}
      {notes.length > 0 && (
        <ol className="space-y-3 text-sm" aria-label="Contact log">
          {notes.map((n) => (
            <NoteItem key={n.id} note={n} />
          ))}
        </ol>
      )}
    </Card>
  )
}

function NoteItem({ note }: { note: CollectionNote }) {
  return (
    <li className="space-y-0.5 border-l-2 pl-3">
      <p className="flex flex-wrap items-center gap-x-2 font-medium">
        {OUTCOME_LABELS[note.outcome]}
        {note.promise && <PromiseChip promise={note.promise} />}
      </p>
      {note.promise && (
        <p>
          {money(note.promise.amount)} by {day(note.promise.date)}
          {note.promise.paidSince > 0 && note.promise.status !== 'KEPT' && ` · ${money(note.promise.paidSince)} paid so far`}
        </p>
      )}
      {note.note && <p className="text-muted-foreground">{note.note}</p>}
      <p className="text-xs text-muted-foreground">
        {day(note.contactedOn)}
        {note.authorName && ` · ${note.authorName}`}
      </p>
    </li>
  )
}

export function PromiseChip({ promise }: { promise: PromiseToPay }) {
  return (
    <span
      className={cn(
        'rounded-full px-2 py-0.5 text-xs font-medium',
        promise.status === 'KEPT' && 'bg-brand/10 text-brand',
        promise.status === 'BROKEN' && 'bg-destructive/10 text-destructive',
        promise.status === 'PENDING' && 'bg-muted text-foreground',
      )}
    >
      {PROMISE_LABELS[promise.status]}
    </span>
  )
}

function AddNote({ loan, onAdded }: { loan: LoanDetail; onAdded: () => void }) {
  const id = useId()
  const [outcome, setOutcome] = useState<CollectionOutcome>('NO_ANSWER')
  const [amount, setAmount] = useState(loan.nextDue ? loan.nextDue.amount.toFixed(2) : '')
  const [date, setDate] = useState(loan.businessDate)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const promise = outcome === 'PROMISE_TO_PAY'
  const latest = addDays(loan.businessDate, 60)

  async function submit() {
    if (promise && !(Number(amount) > 0)) return setError('Enter the amount promised.')
    setBusy(true)
    setError(null)
    try {
      await collections.add(loan.id, {
        outcome,
        promisedAmount: promise ? Number(amount) : undefined,
        promisedDate: promise ? date : undefined,
        note: note.trim() || undefined,
      })
      setNote('')
      onAdded()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t save the note. Try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form
      className="space-y-3"
      noValidate
      onSubmit={(event) => {
        event.preventDefault()
        void submit()
      }}
    >
      <div className="space-y-1.5">
        <Label htmlFor={`${id}-outcome`}>Contact outcome</Label>
        <Select id={`${id}-outcome`} value={outcome} onChange={(e) => setOutcome(e.target.value as CollectionOutcome)}>
          {OUTCOMES.map((o) => (
            <option key={o} value={o}>
              {OUTCOME_LABELS[o]}
            </option>
          ))}
        </Select>
      </div>
      {promise && (
        <div className="grid grid-cols-2 gap-2">
          <div className="space-y-1.5">
            <Label htmlFor={`${id}-amount`}>Amount</Label>
            <Input
              id={`${id}-amount`}
              inputMode="decimal"
              value={amount}
              onChange={(e) => setAmount(e.target.value.replace(/[^0-9.]/g, ''))}
              className="font-mono"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor={`${id}-date`}>By</Label>
            <Input
              id={`${id}-date`}
              type="date"
              value={date}
              min={loan.businessDate}
              max={latest}
              onChange={(e) => setDate(e.target.value)}
            />
          </div>
        </div>
      )}
      <div className="space-y-1.5">
        <Label htmlFor={`${id}-note`}>Note</Label>
        <Textarea
          id={`${id}-note`}
          rows={2}
          maxLength={500}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder="Optional"
        />
      </div>
      <Button type="submit" variant="outline" className="w-full" disabled={busy}>
        {busy ? 'Saving…' : 'Log contact'}
      </Button>
      {error && <Alert tone="error">{error}</Alert>}
    </form>
  )
}

/** "2027-01-10" plus n days, as an ISO date; UTC so no time zone shifts the day. */
function addDays(iso: string, days: number): string {
  const d = new Date(`${iso}T00:00:00Z`)
  d.setUTCDate(d.getUTCDate() + days)
  return d.toISOString().slice(0, 10)
}
