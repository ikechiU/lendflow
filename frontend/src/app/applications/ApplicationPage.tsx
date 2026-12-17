import { useId, useState } from 'react'
import { Banknote, ChevronLeft, CircleCheck, ShieldCheck, Users } from 'lucide-react'
import { Link, useLocation, useNavigate, useParams } from 'react-router'
import type { ApplicationDetail } from '@/api/types'
import { ApiError } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { buttonVariants } from '@/components/ui/button-variants'
import { Card } from '@/components/ui/card'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { CreditCheckCard } from '@/loans/CreditCheckCard'
import { Disclosure } from '@/loans/Disclosure'
import { DtiGauge } from '@/loans/DtiGauge'
import { EMPLOYMENT_LABELS, METHOD_LABELS, STATUS_LABELS, TIMELINE_LABELS } from '@/loans/labels'
import { ScheduleTable } from '@/loans/ScheduleTable'
import { StatusChip } from '@/loans/StatusChip'
import { applications } from '@/loans/api'
import { installmentWord, money, percent } from '@/lib/format'
import { dateTime } from '@/lib/timeText'
import { useLoad } from '@/lib/useLoad'

export function ApplicationPage() {
  const { user } = useSession()
  const { id } = useParams()
  const location = useLocation()
  const justSubmitted = (location.state as { justSubmitted?: boolean } | null)?.justSubmitted
  const load = useLoad(() => applications.get(Number(id)), `${user?.id}:${id}`)

  if (load.error) return <LoadError error={load.error} onRetry={load.reload} />
  if (!load.data) return <LoadingBlock rows={5} label="Loading application" />
  const a = load.data
  const staff = user?.role !== 'BORROWER'

  return (
    <div className="space-y-6">
      <Link to="/app/applications" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ChevronLeft className="size-4" aria-hidden="true" /> {staff ? 'Application queue' : 'My applications'}
      </Link>

      {justSubmitted && a.status === 'SUBMITTED' && (
        <Alert tone="info" className="flex items-start gap-2">
          <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
          Application submitted. A loan officer will review it. Try it yourself: switch to Loan Officer in the demo banner.
        </Alert>
      )}

      <header className="flex flex-wrap items-start justify-between gap-4">
        <div className="space-y-1">
          <p className="font-mono text-sm text-muted-foreground">Application #{a.id}</p>
          <h1 className="text-3xl font-semibold">
            {money(a.amount)} {a.product.name.toLowerCase()}
          </h1>
          <p className="text-sm text-muted-foreground">
            {staff ? `${a.borrower.fullName} · ` : ''}
            {a.termCount} {installmentWord(a.product.frequency)} payments · {percent(a.product.annualRatePercent)} {METHOD_LABELS[a.product.interestMethod].toLowerCase()}
          </p>
        </div>
        <StatusChip status={a.status} className="text-sm" />
      </header>

      <div className="grid gap-6 lg:grid-cols-[1fr_360px]">
        <div className="space-y-6">
          {a.quote && (
            <Card className="space-y-4 p-5">
              <div className="flex flex-wrap items-end justify-between gap-2">
                <h2 className="text-lg font-semibold">Cost of borrowing</h2>
                <p className="text-sm text-muted-foreground">
                  <span className="font-mono text-lg font-semibold text-foreground">{money(a.quote.installmentAmount)}</span> per{' '}
                  {a.product.frequency === 'WEEKLY' ? 'week' : 'month'}
                </p>
              </div>
              <Disclosure quote={a.quote} method={a.product.interestMethod} />
            </Card>
          )}
          {a.dti && (
            <Card className="p-5">
              <DtiGauge dti={a.dti} />
            </Card>
          )}
          {staff && <CreditCheckCard application={a} onChange={load.set} />}
          <Card className="space-y-3 p-5">
            <h2 className="text-lg font-semibold">Borrower</h2>
            <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-sm">
              <dt className="text-muted-foreground">Name</dt>
              <dd>{a.borrower.fullName}</dd>
              {staff && (
                <>
                  <dt className="text-muted-foreground">Email</dt>
                  <dd>{a.borrower.email}</dd>
                </>
              )}
              <dt className="text-muted-foreground">Employment</dt>
              <dd>{a.employmentStatus ? EMPLOYMENT_LABELS[a.employmentStatus] : '—'}</dd>
              <dt className="text-muted-foreground">Purpose</dt>
              <dd>{a.purpose ?? '—'}</dd>
            </dl>
          </Card>
          {a.quote && (
            <Card className="space-y-3 p-5">
              <h2 className="text-lg font-semibold">Repayment schedule</h2>
              <ScheduleTable quote={a.quote} />
            </Card>
          )}
        </div>

        <aside className="space-y-6 max-lg:order-first">
          {a.loanId != null && (
            <Link to={`/app/loans/${a.loanId}`} className={buttonVariants({ variant: 'brand', className: 'w-full' })}>
              <Banknote aria-hidden="true" /> View loan #{a.loanId}
            </Link>
          )}
          {a.actions.canDisburse && <DisbursePanel application={a} />}
          {staff ? <DecisionPanel application={a} onChange={load.set} /> : <BorrowerPanel application={a} onChange={load.set} />}
          <Timeline application={a} />
        </aside>
      </div>
    </div>
  )
}

function BorrowerPanel({ application: a, onChange }: { application: ApplicationDetail; onChange: (a: ApplicationDetail) => void }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)

  async function withdraw() {
    setBusy(true)
    setError(null)
    try {
      onChange(await applications.withdraw(a.id))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t withdraw. Try again.')
    } finally {
      setBusy(false)
      setConfirming(false)
    }
  }

  const message: Partial<Record<ApplicationDetail['status'], string>> = {
    DRAFT: 'This application is a draft. Finish it to submit.',
    SUBMITTED: 'Waiting for a loan officer.',
    PENDING_SECOND_APPROVAL: 'Approved once. Because of the amount, a second approver must sign off.',
    APPROVED: 'Approved. A loan officer will pay it out next.',
    DISBURSED: 'Paid out. Your loan and its payments are on the loan page.',
    DECLINED: 'This application was declined.',
    WITHDRAWN: 'You withdrew this application.',
  }

  return (
    <Card className="space-y-4 p-5">
      <h2 className="text-lg font-semibold">Status</h2>
      <p className="text-sm">{message[a.status]}</p>
      {a.status === 'DRAFT' && (
        <Link to={`/app/apply/${a.id}`} className={buttonVariants({ variant: 'brand', className: 'w-full' })}>
          Continue application
        </Link>
      )}
      {a.actions.canWithdraw &&
        (confirming ? (
          <div className="space-y-2 rounded-md border p-3">
            <p className="text-sm">Withdraw this application? This can’t be undone.</p>
            <div className="flex gap-2">
              <Button size="sm" variant="outline" onClick={() => setConfirming(false)} disabled={busy}>
                Keep it
              </Button>
              <Button size="sm" className="bg-destructive text-destructive-foreground hover:bg-destructive/90" onClick={() => void withdraw()} disabled={busy}>
                Withdraw
              </Button>
            </div>
          </div>
        ) : (
          <Button variant="outline" className="w-full" onClick={() => setConfirming(true)}>
            Withdraw application
          </Button>
        ))}
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}

/** Paying out an approved application creates the loan; the schedule is dated from today's business date. */
function DisbursePanel({ application: a }: { application: ApplicationDetail }) {
  const navigate = useNavigate()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  if (!a.quote) return null
  const quote = a.quote

  async function disburse() {
    setBusy(true)
    setError(null)
    try {
      const loan = await applications.disburse(a.id)
      navigate(`/app/loans/${loan.id}`, { state: { justDisbursed: true } })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t disburse. Check the loan book before trying again.')
      setBusy(false)
    }
  }

  return (
    <Card className="space-y-4 border-brand/40 p-5">
      <h2 className="text-lg font-semibold">Disburse</h2>
      <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 text-sm">
        <dt className="text-muted-foreground">Principal</dt>
        <dd className="text-right font-mono">{money(quote.principal)}</dd>
        <dt className="text-muted-foreground">Fee withheld</dt>
        <dd className="text-right font-mono">−{money(quote.fee)}</dd>
        <dt className="font-medium">Paid to borrower</dt>
        <dd className="text-right font-mono font-semibold">{money(quote.netDisbursed)}</dd>
      </dl>
      <p className="text-xs text-muted-foreground">
        The schedule starts on today’s business date, so the first payment is due one{' '}
        {a.product.frequency === 'WEEKLY' ? 'week' : 'month'} later. Rate, fee and term are the ones the borrower applied with.
      </p>
      <Button variant="brand" className="w-full" disabled={busy} onClick={() => void disburse()}>
        {busy ? 'Disbursing…' : `Disburse ${money(quote.netDisbursed)}`}
      </Button>
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}

function DecisionPanel({ application: a, onChange }: { application: ApplicationDetail; onChange: (a: ApplicationDetail) => void }) {
  const { user } = useSession()
  const noteId = useId()
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState<'approve' | 'decline' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [noteError, setNoteError] = useState<string | null>(null)
  const { actions } = a
  const first = a.approvals.find((x) => x.level === 1 && x.decision === 'APPROVED')

  if (!a.status.match(/SUBMITTED|PENDING_SECOND_APPROVAL/)) {
    const final = a.approvals.at(-1)
    return (
      <Card className="space-y-3 p-5">
        <h2 className="text-lg font-semibold">Decision</h2>
        <p className="text-sm">
          {STATUS_LABELS[a.status]}
          {final && ` by ${final.approver.fullName}`}
          {a.decidedAt && ` on ${dateTime(a.decidedAt)}`}.
        </p>
        <Approvals application={a} />
      </Card>
    )
  }

  async function decide(kind: 'approve' | 'decline') {
    if (kind === 'decline' && !note.trim()) {
      setNoteError('Add a note explaining the decline.')
      return
    }
    setBusy(kind)
    setError(null)
    setNoteError(null)
    try {
      onChange(kind === 'approve' ? await applications.approve(a.id, note.trim()) : await applications.decline(a.id, note.trim()))
      setNote('')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t save the decision. Try again.')
    } finally {
      setBusy(null)
    }
  }

  return (
    <Card className="space-y-4 p-5">
      <h2 className="text-lg font-semibold">{a.status === 'PENDING_SECOND_APPROVAL' ? 'Second approval' : 'Decision'}</h2>

      {a.status === 'PENDING_SECOND_APPROVAL' && first && (
        <p className="flex items-start gap-2 rounded-md bg-violet-50 px-3 py-2 text-sm text-violet-950 dark:bg-violet-950 dark:text-violet-200">
          <Users className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          {first.approver.fullName} approved this first. A different approver whose limit covers {money(a.amount)} must sign off.
        </p>
      )}
      {actions.approveOutcome === 'PENDING_SECOND_APPROVAL' && (
        <p className="flex items-start gap-2 rounded-md bg-violet-50 px-3 py-2 text-sm text-violet-950 dark:bg-violet-950 dark:text-violet-200">
          <ShieldCheck className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          {money(a.amount)} is above your {money(user?.approvalLimit)} limit. Approving records the first approval; an admin gives the second.
        </p>
      )}
      {actions.blockedReason && <Alert tone="warning">{actions.blockedReason}</Alert>}

      {(actions.canApprove || actions.canDecline) && (
        <form
          className="space-y-3"
          onSubmit={(event) => {
            event.preventDefault()
            void decide('approve')
          }}
        >
          <div className="space-y-1.5">
            <Label htmlFor={noteId}>Note</Label>
            <Textarea
              id={noteId}
              rows={3}
              maxLength={500}
              value={note}
              onChange={(e) => {
                setNote(e.target.value)
                setNoteError(null)
              }}
              aria-invalid={noteError ? true : undefined}
              aria-describedby={noteError ? `${noteId}-error` : `${noteId}-hint`}
              placeholder="Required to decline, optional to approve"
            />
            {noteError ? (
              <p id={`${noteId}-error`} className="text-sm text-destructive">
                {noteError}
              </p>
            ) : (
              <p id={`${noteId}-hint`} className="text-xs text-muted-foreground">
                Shown in the timeline and the audit log.
              </p>
            )}
          </div>
          <div className="grid grid-cols-2 gap-2">
            <Button type="button" variant="outline" disabled={!actions.canDecline || busy !== null} onClick={() => void decide('decline')}>
              Decline
            </Button>
            <Button type="submit" variant="brand" disabled={!actions.canApprove || busy !== null}>
              {actions.approveOutcome === 'PENDING_SECOND_APPROVAL' ? 'Approve (1 of 2)' : 'Approve'}
            </Button>
          </div>
        </form>
      )}
      {error && <Alert tone="error">{error}</Alert>}
      <Approvals application={a} />
    </Card>
  )
}

function Approvals({ application: a }: { application: ApplicationDetail }) {
  if (a.approvals.length === 0) return null
  return (
    <ul className="space-y-2 border-t pt-3 text-sm">
      {a.approvals.map((x) => (
        <li key={x.level}>
          <span className="font-medium">
            Level {x.level}: {x.decision === 'APPROVED' ? 'approved' : 'declined'}
          </span>{' '}
          by {x.approver.fullName}
          {x.note && <span className="block text-muted-foreground">“{x.note}”</span>}
        </li>
      ))}
    </ul>
  )
}

function Timeline({ application: a }: { application: ApplicationDetail }) {
  return (
    <Card className="space-y-3 p-5">
      <h2 className="text-lg font-semibold">Timeline</h2>
      <ol className="relative space-y-4 border-l pl-5">
        {a.timeline.map((entry, i) => (
          <li key={i} className="relative text-sm">
            <span className="absolute top-1.5 -left-[25px] size-2.5 rounded-full border-2 border-card bg-brand" aria-hidden="true" />
            <p className="font-medium">{TIMELINE_LABELS[entry.action] ?? entry.action}</p>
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
