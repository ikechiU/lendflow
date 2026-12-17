import { useId, type ReactNode } from 'react'
import { Link } from 'react-router'
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { Dashboard } from '@/api/types'
import { useSession } from '@/auth/useSession'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Card } from '@/components/ui/card'
import { dashboardApi } from '@/dashboard/api'
import { BUCKET_LABELS, collectionRate, monthLabel, ratio } from '@/dashboard/format'
import { day, money, moneyWhole } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'

/** Due is blue, collected is green. Each theme has its own validated pair in index.css. */
const DUE = 'var(--chart-due)'
const COLLECTED = 'var(--chart-collected)'
const AXIS = 'var(--muted-foreground)'
const GRID = 'var(--border)'
/** Tooltip text stays in the text colour; the swatch in the legend carries the series. */
const TOOLTIP = {
  cursor: { fill: 'var(--muted)' },
  contentStyle: { background: 'var(--card)', border: '1px solid var(--border)', borderRadius: 8, fontSize: 12 },
  itemStyle: { color: 'var(--foreground)' },
  labelStyle: { color: 'var(--foreground)', fontWeight: 600 },
}

/** Portfolio health as of the business date: risk, aging and collections. */
export function DashboardPage() {
  const { user } = useSession()
  const load = useLoad(() => dashboardApi.get(), `${user?.id}:dashboard`)
  const d = load.data
  return (
    <div className="space-y-8">
      <header className="space-y-1">
        <h1 className="text-2xl font-semibold">Dashboard</h1>
        <p className="text-muted-foreground">
          The portfolio as of {d ? day(d.asOf) : 'the business date'}.{' '}
          {user?.demo && user.role === 'ADMIN' && 'Move the time machine on Home to watch loans age.'}
        </p>
      </header>
      {load.error ? (
        <LoadError error={load.error} onRetry={load.reload} />
      ) : !d ? (
        <LoadingBlock rows={6} label="Loading dashboard" />
      ) : (
        <DashboardBody d={d} />
      )}
    </div>
  )
}

function DashboardBody({ d }: { d: Dashboard }) {
  const s = d.summary
  return (
    <>
      <section aria-label="Portfolio" className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <Stat label="Active loans" value={String(s.activeLoans)} />
        <Stat label="Outstanding principal" value={moneyWhole(s.outstandingPrincipal)} />
        <Stat label="Past due" value={money(s.pastDue)} note="Unpaid on installments due before today" />
        <Stat
          label="Disbursed this month"
          value={moneyWhole(s.disbursedThisMonth)}
          note={`${s.loansDisbursedThisMonth} ${s.loansDisbursedThisMonth === 1 ? 'loan' : 'loans'}`}
        />
      </section>

      <section aria-labelledby="par-heading" className="space-y-3">
        <div>
          <h2 id="par-heading" className="text-lg font-semibold">
            Portfolio at risk
          </h2>
          <p className="text-sm text-muted-foreground">
            Share of outstanding principal on loans more than this many days late. The whole loan counts, not just the
            late payment.
          </p>
        </div>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {d.par.map((p) => (
            <Stat
              key={p.days}
              label={`PAR ${p.days}`}
              value={ratio(p.ratio)}
              note={`${moneyWhole(p.principal)} · ${p.loans} ${p.loans === 1 ? 'loan' : 'loans'}`}
            />
          ))}
        </div>
      </section>

      <div className="grid gap-6 lg:grid-cols-2">
        <ChartCard
          title="Aging"
          description="Outstanding principal by how late each loan is."
          table={
            <DataTable
              headers={['Days late', 'Loans', 'Principal']}
              rows={d.aging.map((a) => [BUCKET_LABELS[a.bucket], String(a.loans), money(a.principal)])}
            />
          }
        >
          <ResponsiveContainer width="100%" height={240}>
            <BarChart data={d.aging.map((a) => ({ name: BUCKET_LABELS[a.bucket], principal: a.principal, loans: a.loans }))}>
              <CartesianGrid vertical={false} stroke={GRID} />
              <XAxis dataKey="name" tick={{ fill: AXIS, fontSize: 12 }} axisLine={false} tickLine={false} />
              <YAxis tickFormatter={compact} tick={{ fill: AXIS, fontSize: 12 }} axisLine={false} tickLine={false} width={56} />
              <Tooltip
                {...TOOLTIP}
                formatter={(value, _name, item) => [`${money(Number(value))} · ${item.payload.loans} loans`, 'Principal']}
              />
              <Bar dataKey="principal" name="Principal" fill={COLLECTED} radius={[4, 4, 0, 0]} maxBarSize={48} />
            </BarChart>
          </ResponsiveContainer>
        </ChartCard>

        <ChartCard
          title="Collections"
          description="What fell due each month against what was collected. Early payments can push collected above due."
          table={
            <DataTable
              headers={['Month', 'Due', 'Collected', 'Rate']}
              rows={d.collections.map((c) => {
                const rate = collectionRate(c.due, c.collected)
                return [monthLabel(c.month), money(c.due), money(c.collected), rate === null ? '—' : ratio(rate)]
              })}
            />
          }
        >
          <ResponsiveContainer width="100%" height={240}>
            <BarChart data={d.collections.map((c) => ({ ...c, name: monthLabel(c.month) }))} barGap={2}>
              <CartesianGrid vertical={false} stroke={GRID} />
              <XAxis dataKey="name" tick={{ fill: AXIS, fontSize: 12 }} axisLine={false} tickLine={false} />
              <YAxis tickFormatter={compact} tick={{ fill: AXIS, fontSize: 12 }} axisLine={false} tickLine={false} width={56} />
              <Tooltip
                {...TOOLTIP}
                itemSorter={(item) => (item.dataKey === 'due' ? 0 : 1)}
                formatter={(value) => money(Number(value))}
              />
              <Legend
                iconType="square"
                itemSorter={null}
                wrapperStyle={{ fontSize: 12 }}
                formatter={(value) => <span className="text-foreground">{value}</span>}
              />
              <Bar dataKey="due" name="Due" fill={DUE} radius={[4, 4, 0, 0]} maxBarSize={28} />
              <Bar dataKey="collected" name="Collected" fill={COLLECTED} radius={[4, 4, 0, 0]} maxBarSize={28} />
            </BarChart>
          </ResponsiveContainer>
        </ChartCard>
      </div>

      <section aria-labelledby="overdue-heading" className="space-y-3">
        <h2 id="overdue-heading" className="text-lg font-semibold">
          Most overdue
        </h2>
        {d.mostOverdue.length === 0 ? (
          <p className="text-sm text-muted-foreground">No loans are late.</p>
        ) : (
          <Card className="overflow-x-auto p-0">
            <table className="w-full text-sm">
              <thead>
                <tr className="border-b text-left text-xs text-muted-foreground">
                  <th scope="col" className="px-4 py-2 font-medium">Loan</th>
                  <th scope="col" className="px-4 py-2 font-medium">Borrower</th>
                  <th scope="col" className="px-4 py-2 text-right font-medium">Days late</th>
                  <th scope="col" className="px-4 py-2 text-right font-medium">Past due</th>
                  <th scope="col" className="px-4 py-2 text-right font-medium">Principal</th>
                </tr>
              </thead>
              <tbody>
                {d.mostOverdue.map((l) => (
                  <tr key={l.loanId} className="border-b last:border-0">
                    <td className="px-4 py-2">
                      <Link to={`/app/loans/${l.loanId}`} className="font-medium text-brand underline-offset-4 hover:underline">
                        #{l.loanId}
                      </Link>
                    </td>
                    <td className="px-4 py-2">{l.borrower}</td>
                    <td className="px-4 py-2 text-right font-mono">{l.daysPastDue}</td>
                    <td className="px-4 py-2 text-right font-mono">{money(l.pastDue)}</td>
                    <td className="px-4 py-2 text-right font-mono">{money(l.principal)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </Card>
        )}
      </section>
    </>
  )
}

function compact(value: number): string {
  return new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', notation: 'compact', maximumFractionDigits: 1 }).format(value)
}

function Stat({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <Card className="space-y-1 p-5">
      <p className="text-sm text-muted-foreground">{label}</p>
      <p className="font-mono text-2xl font-semibold">{value}</p>
      {note && <p className="text-xs text-muted-foreground">{note}</p>}
    </Card>
  )
}

function ChartCard({ title, description, table, children }: { title: string; description: string; table: ReactNode; children: ReactNode }) {
  const id = useId()
  return (
    <Card className="space-y-3 p-5">
      <div>
        <h2 id={id} className="text-lg font-semibold">
          {title}
        </h2>
        <p className="text-sm text-muted-foreground">{description}</p>
      </div>
      <figure aria-labelledby={id} className="m-0">
        {children}
      </figure>
      <details className="text-sm">
        <summary className="cursor-pointer text-muted-foreground">Show as table</summary>
        <div className="mt-2">{table}</div>
      </details>
    </Card>
  )
}

function DataTable({ headers, rows }: { headers: string[]; rows: string[][] }) {
  return (
    <table className="w-full text-sm">
      <thead>
        <tr className="border-b text-left text-xs text-muted-foreground">
          {headers.map((h, i) => (
            <th key={h} scope="col" className={i === 0 ? 'py-1.5 font-medium' : 'py-1.5 text-right font-medium'}>
              {h}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r[0]} className="border-b last:border-0">
            {r.map((cell, i) => (
              <td key={i} className={i === 0 ? 'py-1.5' : 'py-1.5 text-right font-mono'}>
                {cell}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  )
}
