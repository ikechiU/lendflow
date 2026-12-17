import { useId, useRef, useState } from 'react'
import { ChevronLeft, CircleCheck, TriangleAlert } from 'lucide-react'
import { Link, useLocation, useParams } from 'react-router'
import type { InstallmentRow, InstallmentView, LoanDetail, RepaymentRow } from '@/api/types'
import { ApiError } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { INSTALLMENT_LABELS, LOAN_TIMELINE_LABELS, METHOD_LABELS } from '@/loans/labels'
import { LoanStatusChip } from '@/loans/StatusChip'
import { loans } from '@/loans/api'
import { day, installmentWord, money, percent } from '@/lib/format'
import { dateTime } from '@/lib/timeText'
import { useLoad } from '@/lib/useLoad'
import { scheduleWindow } from '@/loans/scheduleWindow'
import { allocationText } from '@/loans/allocationText'
import { cn } from '@/lib/utils'
import { CheckoutReturn, PayByCard } from './CardPayment'
import { CollectionNotes } from './CollectionNotes'
import { PayoffCard } from './Payoff'

export function LoanPage() {
  const { user } = useSession()
  const { id } = useParams()
  const load = useLoad(() => loans.get(Number(id)), `${user?.id}:${id}`)
  const [recorded, setRecorded] = useState<RepaymentRow | null>(null)
  const justDisbursed = (useLocation().state as { justDisbursed?: boolean } | null)?.justDisbursed

  if (load.error) return <LoadError error={load.error} onRetry={load.reload} />
  if (!load.data) return <LoadingBlock rows={5} label="Loading loan" />
  const loan = load.data
  const staff = user?.role !== 'BORROWER'

  return (
    <div className="space-y-6">
      <Link to="/app/loans" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ChevronLeft className="size-4" aria-hidden="true" /> {staff ? 'Loan book' : 'My loans'}
      </Link>

      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <p className="font-mono text-sm text-muted-foreground">
            Loan #{loan.id} ·{' '}
            <Link to={`/app/applications/${loan.applicationId}`} className="underline-offset-2 hover:underline">
              application #{loan.applicationId}
            </Link>
          </p>
          <h1 className="text-3xl font-semibold">
            {money(loan.principal)} {loan.product.name.toLowerCase()}
          </h1>
          <p className="text-sm text-muted-foreground">
            {staff ? `${loan.borrower.fullName} · ` : ''}
            {loan.termCount} {installmentWord(loan.frequency)} payments of {money(loan.installmentAmount)} ·{' '}
            {percent(loan.annualRatePercent)} {METHOD_LABELS[loan.interestMethod].toLowerCase()}
          </p>
        </div>
        <LoanStatusChip status={loan.status} daysPastDue={loan.daysPastDue} className="text-sm" />
      </header>

      <CheckoutReturn onPaid={load.reload} />
      {justDisbursed && loan.repayments.length === 0 && (
        <Alert tone="info" className="flex items-start gap-2">
          <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
          Disbursed {money(loan.disclosure.amountFinanced)} to {loan.borrower.fullName}. The first payment is due{' '}
          {day(loan.installments[0]?.dueDate)}.
        </Alert>
      )}
      {loan.daysPastDue > 0 && loan.nextDue && (
        <Alert tone="warning" className="flex items-start gap-2">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          Payment {loan.nextDue.number} was due {day(loan.nextDue.dueDate)}, {loan.daysPastDue}{' '}
          {loan.daysPastDue === 1 ? 'day' : 'days'} ago. {money(loan.nextDue.amount)} is still owed on it.
        </Alert>
      )}
      {loan.status === 'CLOSED' && (
        <Alert tone="info" className="flex items-start gap-2">
          <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
          Paid off on {day(loan.closedOn)}. Nothing more is owed.
          {loan.balances.interestWaived > 0 && ` Paying early saved ${money(loan.balances.interestWaived)} in interest.`}
        </Alert>
      )}

      <Kpis loan={loan} />

      <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
        <div className="min-w-0 space-y-6">
          <Card className="space-y-3 p-5">
            <h2 className="text-lg font-semibold">Schedule</h2>
            <Installments rows={loan.installments} />
          </Card>
          <Card className="space-y-3 p-5">
            <h2 className="text-lg font-semibold">Payments</h2>
            <Payments rows={loan.repayments} highlight={recorded?.id} />
          </Card>
          <Card className="space-y-3 p-5">
            <h2 className="text-lg font-semibold">Cost of borrowing</h2>
            <LoanTerms loan={loan} />
          </Card>
        </div>
        <aside
          className={cn(
            'space-y-6',
            (loan.actions.canRecordRepayment || loan.actions.canPayByCard) && 'max-lg:order-first',
          )}
        >
          {loan.actions.canPayByCard && <PayByCard loan={loan} />}
          {loan.status === 'ACTIVE' && (
            <PayoffCard
              loan={loan}
              onRecorded={(result) => {
                load.set(result.loan)
                setRecorded(result.repayment)
              }}
            />
          )}
          {loan.actions.canRecordRepayment && (
            <RecordRepayment
              key={loan.repayments.length}
              loan={loan}
              onRecorded={(result) => {
                load.set(result.loan)
                setRecorded(result.repayment)
              }}
            />
          )}
          {recorded && (
            <Alert tone="info" className="flex items-start gap-2">
              <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
              Recorded {money(recorded.amount)}. {allocationText(recorded)}
            </Alert>
          )}
          {staff && <CollectionNotes loan={loan} />}
          <Timeline loan={loan} />
        </aside>
      </div>
    </div>
  )
}

function Kpis({ loan }: { loan: LoanDetail }) {
  const b = loan.balances
  const tiles = [
    {
      label: 'Outstanding',
      value: money(b.totalOutstanding),
      hint:
        b.penaltyOutstanding > 0
          ? `Includes ${money(b.penaltyOutstanding)} late fees`
          : `${money(b.principalOutstanding)} principal`,
    },
    {
      label: 'Next payment',
      value: loan.nextDue ? money(loan.nextDue.amount) : '—',
      hint: loan.nextDue ? `Due ${day(loan.nextDue.dueDate)}` : 'Nothing due',
    },
    { label: 'Paid to date', value: money(b.totalPaid), hint: `${money(b.interestPaid)} interest` },
    {
      label: 'Days past due',
      value: String(loan.daysPastDue),
      hint: `As of ${day(loan.businessDate)}`,
      alert: loan.daysPastDue > 0,
    },
  ]
  return (
    <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
      {tiles.map((t) => (
        <div key={t.label} className={cn('rounded-xl border bg-card p-4', t.alert && 'border-orange-300 bg-orange-50 dark:border-orange-800 dark:bg-orange-950/60')}>
          <dt className="text-xs font-medium tracking-wide text-muted-foreground uppercase">{t.label}</dt>
          <dd className={cn('mt-1 font-mono text-xl font-semibold', t.alert && 'text-orange-900 dark:text-orange-300')}>{t.value}</dd>
          <dd className="text-xs text-muted-foreground">{t.hint}</dd>
        </div>
      ))}
    </dl>
  )
}

const VIEW_TONES: Record<InstallmentView, string> = {
  PAID: 'bg-teal-100 text-teal-900 dark:bg-teal-950 dark:text-teal-200',
  PARTIAL: 'bg-sky-100 text-sky-900 dark:bg-sky-950 dark:text-sky-200',
  OVERDUE: 'bg-orange-100 text-orange-900 dark:bg-orange-950 dark:text-orange-200',
  DUE: 'bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-200',
  UPCOMING: 'bg-stone-100 text-stone-600 dark:bg-stone-800 dark:text-stone-300',
}

function InstallmentChip({ status }: { status: InstallmentView }) {
  return (
    <span className={cn('inline-flex rounded-full px-2 py-0.5 text-xs font-medium whitespace-nowrap', VIEW_TONES[status])}>
      {INSTALLMENT_LABELS[status]}
    </span>
  )
}

/** Long schedules show a window starting just before the oldest unpaid installment, until expanded. */
function Installments({ rows: all }: { rows: InstallmentRow[] }) {
  const [expanded, setExpanded] = useState(false)
  const anyFees = all.some((r) => r.penaltyDue > 0)
  const { rows, before, after, collapsible } = scheduleWindow(all, expanded)
  return (
    <div className="space-y-3">
      {before > 0 && (
        <Button variant="outline" size="sm" onClick={() => setExpanded(true)} aria-expanded={false}>
          Show {before} earlier {before === 1 ? 'installment' : 'installments'} (paid)
        </Button>
      )}
      <table className="hidden w-full text-sm whitespace-nowrap sm:table [&_td]:px-1.5 [&_td:first-child]:pl-0 [&_td:last-child]:pr-0 [&_th]:px-1.5 [&_th:first-child]:pl-0 [&_th:last-child]:pr-0">
        <caption className="sr-only">Installments</caption>
        <thead>
          <tr className="border-b text-left text-xs text-muted-foreground">
            <th scope="col" className="py-2 font-medium">#</th>
            <th scope="col" className="py-2 font-medium">Due</th>
            <th scope="col" className="py-2 text-right font-medium">Principal</th>
            <th scope="col" className="py-2 text-right font-medium">Interest</th>
            {anyFees && <th scope="col" className="py-2 text-right font-medium">Late fee</th>}
            <th scope="col" className="py-2 text-right font-medium">Due total</th>
            <th scope="col" className="py-2 text-right font-medium">Paid</th>
            <th scope="col" className="py-2 pl-4 font-medium">Status</th>
          </tr>
        </thead>
        <tbody className="font-mono">
          {rows.map((row) => (
            <tr key={row.id} className={cn('border-b last:border-0', row.status === 'OVERDUE' && 'bg-orange-50 dark:bg-orange-950/60')}>
              <td className="py-1.5 text-muted-foreground">{row.number}</td>
              <td className="py-1.5 font-sans">{day(row.dueDate)}</td>
              <td className="py-1.5 text-right">{money(row.principalDue)}</td>
              <td className="py-1.5 text-right">
                {row.interestWaived > 0 ? (
                  <span title={`${money(row.interestWaived)} waived at early payoff`}>
                    <s className="text-muted-foreground">{money(row.interestDue)}</s>
                    <span className="block font-sans text-xs text-brand">{money(row.interestWaived)} waived</span>
                  </span>
                ) : (
                  money(row.interestDue)
                )}
              </td>
              {anyFees && (
                <td className={cn('py-1.5 text-right', row.penaltyDue > 0 && 'text-orange-900 dark:text-orange-300')}>
                  {row.penaltyDue > 0 ? money(row.penaltyDue) : '—'}
                </td>
              )}
              <td className="py-1.5 text-right font-medium">{money(row.amountDue)}</td>
              <td className="py-1.5 text-right">{row.amountPaid > 0 ? money(row.amountPaid) : '—'}</td>
              <td className="py-1.5 pl-4 font-sans">
                <InstallmentChip status={row.status} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <ol className="space-y-2 sm:hidden" aria-label="Installments">
        {rows.map((row) => (
          <li key={row.id} className={cn('rounded-lg border p-3 text-sm', row.status === 'OVERDUE' && 'border-orange-300 bg-orange-50 dark:border-orange-800 dark:bg-orange-950/60')}>
            <div className="flex items-center justify-between gap-2">
              <span className="font-medium">
                {row.number}. {day(row.dueDate)}
              </span>
              <InstallmentChip status={row.status} />
            </div>
            <p className="mt-1 text-muted-foreground">
              <span className="font-mono text-foreground">{money(row.amountDue)}</span>
              {row.amountPaid > 0 && row.status !== 'PAID' && <> · {money(row.amountPaid)} paid</>}
              {row.penaltyDue > 0 && <> · includes {money(row.penaltyDue)} late fee</>}
              {row.interestWaived > 0 && <> · {money(row.interestWaived)} interest waived</>}
            </p>
          </li>
        ))}
      </ol>
      {collapsible && (
        <Button variant="outline" size="sm" onClick={() => setExpanded((x) => !x)} aria-expanded={expanded}>
          {expanded ? 'Show fewer' : `Show all ${all.length} installments${after > 0 ? ` (${after} more later)` : ''}`}
        </Button>
      )}
    </div>
  )
}

function Payments({ rows, highlight }: { rows: RepaymentRow[]; highlight?: number }) {
  if (rows.length === 0) return <p className="text-sm text-muted-foreground">No payments yet.</p>
  return (
    <ul className="divide-y text-sm">
      {rows.map((r) => (
        <li key={r.id} className={cn('py-3 first:pt-0 last:pb-0', r.id === highlight && 'rounded-md bg-teal-50 dark:bg-teal-950/60 px-2')}>
          <div className="flex flex-wrap items-baseline justify-between gap-2">
            <span className="font-mono font-semibold">{money(r.amount)}</span>
            <span className="text-muted-foreground">
              {day(r.receivedOn)} · {r.source === 'STRIPE' ? 'Card' : (r.recordedBy ?? 'Recorded')}
            </span>
          </div>
          <ul className="mt-1 space-y-0.5 text-muted-foreground">
            {r.allocations.map((a) => (
              <li key={a.installmentNumber}>
                Installment {a.installmentNumber}:{' '}
                {[
                  a.penalty > 0 && `${money(a.penalty)} late fee`,
                  a.interest > 0 && `${money(a.interest)} interest`,
                  a.principal > 0 && `${money(a.principal)} principal`,
                ]
                  .filter(Boolean)
                  .join(' · ')}
              </li>
            ))}
          </ul>
          {r.note && <p className="mt-1">“{r.note}”</p>}
        </li>
      ))}
    </ul>
  )
}

function LoanTerms({ loan }: { loan: LoanDetail }) {
  const d = loan.disclosure
  const boxes = [
    { label: 'APR', value: percent(d.aprPercent, 2), hint: 'The yearly cost, fees included' },
    { label: 'Finance charge', value: money(d.financeCharge), hint: `${money(d.totalInterest)} interest + ${money(d.fee)} fee` },
    { label: 'Amount financed', value: money(d.amountFinanced), hint: `Paid out ${day(loan.disbursedOn)}` },
    { label: 'Total of payments', value: money(d.totalOfPayments), hint: `Final payment ${day(loan.maturityDate)}` },
  ]
  return (
    <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
      {boxes.map((box) => (
        <div key={box.label} className="rounded-lg border bg-background p-3">
          <dt className="text-xs font-medium tracking-wide text-muted-foreground uppercase">{box.label}</dt>
          <dd className="mt-1 font-mono text-lg font-semibold">{box.value}</dd>
          <dd className="text-xs text-muted-foreground">{box.hint}</dd>
        </div>
      ))}
    </dl>
  )
}

/**
 * The idempotency key is made once per form and reused on retries, so a payment whose response was lost is
 * not recorded twice. After a success the parent remounts this form (keyed on the payment count), which makes a new key.
 */
function RecordRepayment({ loan, onRecorded }: { loan: LoanDetail; onRecorded: (r: { loan: LoanDetail; repayment: RepaymentRow }) => void }) {
  const ids = useId()
  const key = useRef(crypto.randomUUID())
  const [amount, setAmount] = useState(loan.nextDue ? loan.nextDue.amount.toFixed(2) : '')
  const [receivedOn, setReceivedOn] = useState(loan.businessDate)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const outstanding = loan.balances.totalOutstanding

  async function submit() {
    const value = Number(amount)
    if (!(value > 0)) return setError('Enter an amount above zero.')
    if (value > outstanding) return setError(`That is more than the ${money(outstanding)} still owed.`)
    setBusy(true)
    setError(null)
    try {
      onRecorded(
        await loans.recordRepayment(loan.id, { amount: value, receivedOn, note: note.trim() || undefined }, key.current),
      )
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t reach the server. Try again; the payment won’t be recorded twice.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="space-y-4 p-5">
      <h2 className="text-lg font-semibold">Record a payment</h2>
      <form
        className="space-y-3"
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <div className="space-y-1.5">
          <Label htmlFor={`${ids}-amount`}>Amount</Label>
          <Input
            id={`${ids}-amount`}
            inputMode="decimal"
            value={amount}
            onChange={(e) => setAmount(e.target.value.replace(/[^0-9.]/g, ''))}
            aria-describedby={`${ids}-amount-hint`}
            className="font-mono"
          />
          <p id={`${ids}-amount-hint`} className="flex flex-wrap gap-x-3 text-xs text-muted-foreground">
            {loan.nextDue && (
              <button type="button" className="underline-offset-2 hover:underline" onClick={() => setAmount(loan.nextDue!.amount.toFixed(2))}>
                Next due {money(loan.nextDue.amount)}
              </button>
            )}
            <button type="button" className="underline-offset-2 hover:underline" onClick={() => setAmount(outstanding.toFixed(2))}>
              Full balance {money(outstanding)}
            </button>
          </p>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor={`${ids}-date`}>Received on</Label>
          <Input
            id={`${ids}-date`}
            type="date"
            value={receivedOn}
            min={loan.disbursedOn}
            max={loan.businessDate}
            onChange={(e) => setReceivedOn(e.target.value)}
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor={`${ids}-note`}>Note</Label>
          <Textarea
            id={`${ids}-note`}
            rows={2}
            maxLength={500}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="Optional, e.g. bank transfer reference"
          />
        </div>
        <p className="text-xs text-muted-foreground">Applied to the oldest installment first: late fees, then interest, then principal.</p>
        <Button type="submit" variant="brand" className="w-full" disabled={busy}>
          {busy ? 'Recording…' : 'Record payment'}
        </Button>
      </form>
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}

function Timeline({ loan }: { loan: LoanDetail }) {
  return (
    <Card className="space-y-3 p-5">
      <h2 className="text-lg font-semibold">Timeline</h2>
      <ol className="relative space-y-4 border-l pl-5">
        {loan.timeline.map((entry, i) => (
          <li key={i} className="relative text-sm">
            <span className="absolute top-1.5 -left-[25px] size-2.5 rounded-full border-2 border-card bg-brand" aria-hidden="true" />
            <p className="font-medium">{LOAN_TIMELINE_LABELS[entry.action] ?? entry.action}</p>
            <p className="text-muted-foreground">
              {entry.actorName ?? 'System'} · {dateTime(entry.createdAt)}
            </p>
            {entry.note && <p className="mt-1">“{entry.note}”</p>}
          </li>
        ))}
      </ol>
    </Card>
  )
}
