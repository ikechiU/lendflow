import { Link, useSearchParams } from 'react-router'
import type { LoanStatus, LoanSummary } from '@/api/types'
import { useSession } from '@/auth/useSession'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { SearchBox } from '@/components/SearchBox'
import { buttonVariants } from '@/components/ui/button-variants'
import { LoanStatusChip } from '@/loans/StatusChip'
import { loans } from '@/loans/api'
import { day, money } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'
import { ServicingStrip } from './ServicingStrip'

type Tab = { key: string; label: string; statuses: LoanStatus[]; minDpd: number }

const TABS: Tab[] = [
  { key: 'active', label: 'Active', statuses: ['ACTIVE'], minDpd: 0 },
  { key: 'overdue', label: 'Overdue', statuses: ['ACTIVE'], minDpd: 1 },
  { key: 'dpd30', label: '30+ days', statuses: ['ACTIVE'], minDpd: 30 },
  { key: 'closed', label: 'Paid off', statuses: ['CLOSED'], minDpd: 0 },
  { key: 'all', label: 'All', statuses: [], minDpd: 0 },
]

const PAGE_SIZE = 20

/** Officers and admins: the loan book with overdue filters. Borrowers: their loans. */
export function LoansPage() {
  const { user } = useSession()
  const staff = user?.role !== 'BORROWER'
  const [params, setParams] = useSearchParams()
  const tab = staff ? (TABS.find((t) => t.key === params.get('tab')) ?? TABS[0]) : TABS[4]
  const q = staff ? (params.get('q') ?? '') : ''
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)
  const list = useLoad(() => loans.list(tab.statuses, tab.minDpd, q, page, PAGE_SIZE), `${user?.id}:${tab.key}:${q}:${page}`)

  /** A page of a tab, keeping the search. */
  const query = (toPage: number, key = tab.key, name = q): Record<string, string> => ({
    tab: key,
    ...(name && { q: name }),
    ...(toPage > 0 && { page: String(toPage) }),
  })

  return (
    <div className="space-y-6">
      <header className="space-y-1">
        <h1 className="text-3xl font-semibold">{staff ? 'Loan book' : 'My loans'}</h1>
        <p className="text-sm text-muted-foreground">
          {staff ? 'Disbursed loans. Days past due count from the oldest unpaid installment.' : 'Your loans, what is left to pay and when.'}
        </p>
      </header>

      {staff && <ServicingStrip canRun={user?.role === 'ADMIN'} onRan={list.reload} />}

      {staff && (
        <nav aria-label="Filter loans" className="-mx-4 overflow-x-auto px-4 sm:mx-0 sm:px-0">
          <ul className="flex gap-1 border-b">
            {TABS.map((t) => (
              <li key={t.key}>
                <Link
                  to={`?${new URLSearchParams(query(0, t.key))}`}
                  aria-current={t.key === tab.key ? 'page' : undefined}
                  className={cn(
                    '-mb-px block border-b-2 px-3 py-2 text-sm whitespace-nowrap',
                    t.key === tab.key ? 'border-brand font-medium' : 'border-transparent text-muted-foreground hover:text-foreground',
                  )}
                >
                  {t.label}
                </Link>
              </li>
            ))}
          </ul>
        </nav>
      )}

      {staff && (
        <SearchBox label="Find a borrower" value={q} onSearch={(name) => setParams(query(0, tab.key, name), { replace: true })} />
      )}

      {list.error ? (
        <LoadError error={list.error} onRetry={list.reload} />
      ) : !list.data ? (
        <LoadingBlock rows={4} label="Loading loans" />
      ) : list.data.items.length === 0 ? (
        staff ? (
          <EmptyState title="No loans here">{q ? `No borrower here matches “${q}”. Try the All tab.` : 'Nothing matches this filter right now.'}</EmptyState>
        ) : (
          <EmptyState
            title="No loans yet"
            action={
              <Link to="/app/apply" className={buttonVariants({ variant: 'brand' })}>
                Apply for a loan
              </Link>
            }
          >
            Once an application is approved and paid out, the loan shows here.
          </EmptyState>
        )
      ) : (
        <>
          <LoanList items={list.data.items} staff={staff} />
          {list.data.totalPages > 1 && (
            <nav aria-label="Pages" className="flex items-center justify-between text-sm">
              <span className="text-muted-foreground">
                Page {page + 1} of {list.data.totalPages} · {list.data.totalItems} loans
              </span>
              <span className="flex gap-2">
                <button
                  type="button"
                  disabled={page === 0}
                  onClick={() => setParams(query(page - 1))}
                  className={buttonVariants({ variant: 'outline', size: 'sm' })}
                >
                  Previous
                </button>
                <button
                  type="button"
                  disabled={page + 1 >= list.data.totalPages}
                  onClick={() => setParams(query(page + 1))}
                  className={buttonVariants({ variant: 'outline', size: 'sm' })}
                >
                  Next
                </button>
              </span>
            </nav>
          )}
        </>
      )}
    </div>
  )
}

function LoanList({ items, staff }: { items: LoanSummary[]; staff: boolean }) {
  return (
    <>
      <div className="hidden overflow-hidden rounded-xl border bg-card md:block">
        <table className="w-full text-sm">
          <thead className="bg-muted/50 text-left text-xs text-muted-foreground">
            <tr>
              <th scope="col" className="px-4 py-2 font-medium">#</th>
              {staff && <th scope="col" className="px-4 py-2 font-medium">Borrower</th>}
              <th scope="col" className="px-4 py-2 font-medium">Product</th>
              <th scope="col" className="px-4 py-2 text-right font-medium">Principal</th>
              <th scope="col" className="px-4 py-2 text-right font-medium">Outstanding</th>
              <th scope="col" className="px-4 py-2 font-medium">Next due</th>
              <th scope="col" className="px-4 py-2 font-medium">Status</th>
            </tr>
          </thead>
          <tbody>
            {items.map((loan) => (
              <tr key={loan.id} className="relative border-t hover:bg-muted/40">
                <td className="px-4 py-3 font-mono text-muted-foreground">
                  <Link to={`/app/loans/${loan.id}`} className="after:absolute after:inset-0 focus-visible:outline-none">
                    {loan.id}
                    <span className="sr-only">, open loan</span>
                  </Link>
                </td>
                {staff && <td className="px-4 py-3 font-medium">{loan.borrowerName}</td>}
                <td className="px-4 py-3">{loan.productName}</td>
                <td className="px-4 py-3 text-right font-mono">{money(loan.principal)}</td>
                <td className="px-4 py-3 text-right font-mono">{money(loan.totalOutstanding)}</td>
                <td className="px-4 py-3">
                  {loan.nextDueDate ? (
                    <>
                      {day(loan.nextDueDate)} <span className="font-mono text-muted-foreground">{money(loan.nextDueAmount)}</span>
                    </>
                  ) : (
                    '—'
                  )}
                </td>
                <td className="px-4 py-3">
                  <LoanStatusChip status={loan.status} daysPastDue={loan.daysPastDue} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <ul className="space-y-3 md:hidden">
        {items.map((loan) => (
          <li key={loan.id}>
            <Link to={`/app/loans/${loan.id}`} className="block rounded-xl border bg-card p-4 hover:border-foreground/30">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="font-medium">{staff ? loan.borrowerName : loan.productName}</p>
                  <p className="text-sm text-muted-foreground">
                    Loan #{loan.id}
                    {staff && ` · ${loan.productName}`}
                  </p>
                </div>
                <LoanStatusChip status={loan.status} daysPastDue={loan.daysPastDue} />
              </div>
              <div className="mt-3 flex items-center justify-between text-sm">
                <span>
                  <span className="font-mono font-medium">{money(loan.totalOutstanding)}</span>{' '}
                  <span className="text-muted-foreground">left</span>
                </span>
                <span className="text-muted-foreground">{loan.nextDueDate ? `Next ${day(loan.nextDueDate)}` : 'Paid off'}</span>
              </div>
            </Link>
          </li>
        ))}
      </ul>
    </>
  )
}
