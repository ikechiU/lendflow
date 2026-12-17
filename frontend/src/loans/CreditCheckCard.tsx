import { useState } from 'react'
import { CircleCheck, TriangleAlert } from 'lucide-react'
import type { ApplicationDetail, CreditBand, CreditCheck, Tradeline } from '@/api/types'
import { ApiError } from '@/auth/session'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { day, money, percent } from '@/lib/format'
import { cn } from '@/lib/utils'
import { applications } from './api'
import { CREDIT_BAND_LABELS, TRADELINE_KIND_LABELS } from './labels'

const BAND_TEXT: Record<CreditBand, string> = {
  EXCELLENT: 'text-emerald-800 dark:text-emerald-300',
  GOOD: 'text-emerald-800 dark:text-emerald-300',
  FAIR: 'text-amber-800 dark:text-amber-300',
  POOR: 'text-red-800 dark:text-red-300',
  UNSCORED: 'text-muted-foreground',
}

/**
 * The credit report, for officers and admins. It informs the decision and never makes it: approving
 * works with or without a check.
 */
export function CreditCheckCard({ application: a, onChange }: { application: ApplicationDetail; onChange: (a: ApplicationDetail) => void }) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const report = a.creditCheck
  if (!report && !a.actions.canCheckCredit) return null

  async function run() {
    setBusy(true)
    setError(null)
    try {
      onChange(await applications.creditCheck(a.id))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t reach the server. Try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <Card className="space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">Credit check</h2>
        <p className="text-sm text-muted-foreground">
          {report
            ? `${report.provider} · pulled ${day(report.pulledOn)}${report.requestedBy ? ` by ${report.requestedBy}` : ''}`
            : 'See the borrower’s score and the debts other lenders report. The bureau is a mock and its data is made up.'}
        </p>
      </div>
      {report && <Report report={report} declared={a.monthlyDebtPayments ?? 0} declaredDti={a.dti?.ratioPercent} />}
      {a.actions.canCheckCredit && (
        <div className="space-y-2">
          {report && <p className="text-sm">This report was valid until {day(report.validUntil)}.</p>}
          <Button variant="outline" disabled={busy} onClick={() => void run()}>
            {busy ? 'Checking…' : report ? 'Run a new credit check' : 'Run credit check'}
          </Button>
        </div>
      )}
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}

function Report({ report: r, declared, declaredDti }: { report: CreditCheck; declared: number; declaredDti?: number }) {
  return (
    <>
      <p className={cn('font-medium', BAND_TEXT[r.band])}>
        {r.score != null && <span className="mr-2 font-mono text-3xl font-semibold">{r.score}</span>}
        {CREDIT_BAND_LABELS[r.band]}
        {r.score != null && <span className="ml-2 text-sm font-normal text-muted-foreground">on a scale of 300 to 850</span>}
      </p>
      {r.tradelines.length === 0 ? (
        <p className="text-sm">The bureau has no file for this person. They may be new to credit, so judge the application on income and debts.</p>
      ) : (
        <>
          {r.undeclaredDebt > 0 ? (
            <Alert tone="warning" className="flex items-start gap-2">
              <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
              <span>
                Lenders report {money(r.monthlyDebt)} a month in debt payments, {money(r.undeclaredDebt)} more than the {money(declared)}{' '}
                declared. With them, debt-to-income is <span className="font-mono font-semibold">{percent(r.reportedDti.ratioPercent, 1)}</span>
                {declaredDti != null && `, not ${percent(declaredDti, 1)}`}.
              </span>
            </Alert>
          ) : (
            <p className="flex items-start gap-2 text-sm">
              <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
              Lenders report {money(r.monthlyDebt)} a month in debt payments, no more than the {money(declared)} declared.
            </p>
          )}
          <dl className="grid grid-cols-2 gap-x-6 gap-y-3 text-sm sm:grid-cols-4">
            <Figure term="Card limits used" value={r.cardUtilizationPercent == null ? '—' : percent(r.cardUtilizationPercent, 0)} />
            <Figure term="Late payments, 24 months" value={String(r.latePayments)} bad={r.latePayments > 0} />
            <Figure term="In collection" value={String(r.inCollection)} bad={r.inCollection > 0} />
            <Figure term="Applications, 12 months" value={String(r.inquiries)} />
          </dl>
          <Accounts rows={r.tradelines} />
        </>
      )}
    </>
  )
}

function Figure({ term, value, bad }: { term: string; value: string; bad?: boolean }) {
  return (
    <div className="flex flex-col justify-between gap-1">
      <dt className="text-xs text-muted-foreground">{term}</dt>
      <dd className={cn('font-mono text-lg font-semibold', bad && 'text-red-800 dark:text-red-300')}>{value}</dd>
    </div>
  )
}

function Accounts({ rows }: { rows: Tradeline[] }) {
  const note = (t: Tradeline) =>
    [
      t.status === 'IN_COLLECTION' && 'in collection',
      t.status === 'CLOSED' && 'closed',
      t.latePayments > 0 && `${t.latePayments} late`,
      t.kind === 'MORTGAGE' && 'counted as housing',
    ]
      .filter(Boolean)
      .join(' · ')
  return (
    <table className="w-full text-sm">
      <caption className="sr-only">Accounts on the credit report</caption>
      <thead>
        <tr className="border-b text-left text-xs text-muted-foreground">
          <th scope="col" className="py-2 font-medium">Account</th>
          <th scope="col" className="hidden py-2 font-medium sm:table-cell">Opened</th>
          <th scope="col" className="py-2 text-right font-medium">Balance</th>
          <th scope="col" className="py-2 pl-3 text-right font-medium">Monthly</th>
        </tr>
      </thead>
      <tbody>
        {rows.map((t, i) => (
          <tr key={i} className="border-b align-top last:border-0">
            <td className="py-2">
              {TRADELINE_KIND_LABELS[t.kind]}
              <span className="block text-xs text-muted-foreground">{t.lender}</span>
              {note(t) && <span className={cn('block text-xs', t.status === 'IN_COLLECTION' || t.latePayments > 0 ? 'text-red-800 dark:text-red-300' : 'text-muted-foreground')}>{note(t)}</span>}
            </td>
            <td className="hidden py-2 sm:table-cell">{day(t.openedOn)}</td>
            <td className="py-2 text-right font-mono">
              {money(t.balance)}
              <span className="block text-xs text-muted-foreground">of {money(t.limit)}</span>
            </td>
            <td className="py-2 pl-3 text-right font-mono">{money(t.monthlyPayment)}</td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
