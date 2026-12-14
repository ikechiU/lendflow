import { Link, useSearchParams } from 'react-router'
import type { Bucket, CollectionQueue } from '@/api/types'
import { useSession } from '@/auth/useSession'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { Card } from '@/components/ui/card'
import { collections } from '@/collections/api'
import { BUCKET_LABELS, OUTCOME_LABELS } from '@/collections/labels'
import { day, money } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'
import { PromiseChip } from '@/app/loans/CollectionNotes'

const BUCKETS: Bucket[] = ['D1_30', 'D31_60', 'D61_90', 'D90_PLUS']

/** Officers and admins: late loans to work, most overdue first. */
export function CollectionsPage() {
  const { user } = useSession()
  const [params] = useSearchParams()
  const raw = params.get('bucket')
  const bucket = BUCKETS.find((b) => b === raw)
  const load = useLoad(() => collections.queue(bucket), `${user?.id}:collections:${bucket ?? 'all'}`)

  return (
    <div className="space-y-6">
      <header className="space-y-1">
        <h1 className="text-3xl font-semibold">Collections</h1>
        <p className="text-sm text-muted-foreground">
          Loans with a payment past due{load.data ? ` on ${day(load.data.asOf)}` : ''}, most overdue first. Open a loan to
          log a call or a promise to pay.
        </p>
      </header>
      {load.error ? (
        <LoadError error={load.error} onRetry={load.reload} />
      ) : !load.data ? (
        <LoadingBlock rows={4} label="Loading collections" />
      ) : (
        <Body queue={load.data} bucket={bucket} />
      )}
    </div>
  )
}

function Body({ queue, bucket }: { queue: CollectionQueue; bucket?: Bucket }) {
  const total = queue.buckets.reduce((n, b) => n + b.loans, 0)
  return (
    <>
      <nav aria-label="Filter by days past due" className="-mx-4 overflow-x-auto px-4 sm:mx-0 sm:px-0">
        <ul className="flex gap-1 border-b">
          <Tab to="" active={!bucket} label="All" count={total} />
          {queue.buckets.map((b) => (
            <Tab key={b.bucket} to={`?bucket=${b.bucket}`} active={bucket === b.bucket} label={BUCKET_LABELS[b.bucket]} count={b.loans} />
          ))}
        </ul>
      </nav>
      {queue.items.length === 0 ? (
        <EmptyState title="Nothing to collect">No loans are late{bucket ? ' in this range' : ''}.</EmptyState>
      ) : (
        <Card className="overflow-x-auto p-0">
          <table className="w-full text-sm">
            <thead>
              <tr className="border-b text-left text-xs text-muted-foreground">
                <th scope="col" className="px-4 py-2 font-medium">Loan</th>
                <th scope="col" className="px-4 py-2 font-medium">Borrower</th>
                <th scope="col" className="px-4 py-2 text-right font-medium">Days late</th>
                <th scope="col" className="px-4 py-2 text-right font-medium">Past due</th>
                <th scope="col" className="px-4 py-2 font-medium">Last payment</th>
                <th scope="col" className="px-4 py-2 font-medium">Last contact</th>
                <th scope="col" className="px-4 py-2 font-medium">Promise</th>
              </tr>
            </thead>
            <tbody>
              {queue.items.map((i) => (
                <tr key={i.loanId} className="border-b align-top last:border-0">
                  <td className="px-4 py-2.5">
                    <Link to={`/app/loans/${i.loanId}`} className="font-medium text-brand underline-offset-4 hover:underline">
                      #{i.loanId}
                    </Link>
                  </td>
                  <td className="px-4 py-2.5">
                    {i.borrowerName}
                    <span className="block text-xs text-muted-foreground">{i.productName}</span>
                  </td>
                  <td className="px-4 py-2.5 text-right font-mono">{i.daysPastDue}</td>
                  <td className="px-4 py-2.5 text-right font-mono">{money(i.pastDue)}</td>
                  <td className="px-4 py-2.5">{i.lastPaymentOn ? day(i.lastPaymentOn) : <span className="text-muted-foreground">None</span>}</td>
                  <td className="px-4 py-2.5">
                    {i.lastContact ? (
                      <>
                        {OUTCOME_LABELS[i.lastContact.outcome]}
                        <span className="block text-xs text-muted-foreground">{day(i.lastContact.contactedOn)}</span>
                      </>
                    ) : (
                      <span className="text-muted-foreground">Not contacted</span>
                    )}
                  </td>
                  <td className="px-4 py-2.5">
                    {i.promise ? (
                      <>
                        <PromiseChip promise={i.promise} />
                        <span className="block text-xs text-muted-foreground">
                          {money(i.promise.amount)} by {day(i.promise.date)}
                        </span>
                      </>
                    ) : (
                      <span className="text-muted-foreground">—</span>
                    )}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </Card>
      )}
    </>
  )
}

function Tab({ to, active, label, count }: { to: string; active: boolean; label: string; count: number }) {
  return (
    <li>
      <Link
        to={to || '.'}
        aria-current={active ? 'page' : undefined}
        className={cn(
          '-mb-px block border-b-2 px-3 py-2 text-sm whitespace-nowrap',
          active ? 'border-brand font-medium' : 'border-transparent text-muted-foreground hover:text-foreground',
        )}
      >
        {label} <span className="font-mono text-xs text-muted-foreground">{count}</span>
      </Link>
    </li>
  )
}
