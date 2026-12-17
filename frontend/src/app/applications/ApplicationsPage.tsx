import { Plus } from 'lucide-react'
import { Link, useSearchParams } from 'react-router'
import type { ApplicationStatus, ApplicationSummary, StatusCount } from '@/api/types'
import { useSession } from '@/auth/useSession'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { SearchBox } from '@/components/SearchBox'
import { buttonVariants } from '@/components/ui/button-variants'
import { DtiBadge } from '@/loans/DtiGauge'
import { StatusChip } from '@/loans/StatusChip'
import { applications } from '@/loans/api'
import { frequencyWord, money } from '@/lib/format'
import { ago } from '@/lib/timeText'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'

type Tab = { key: string; label: string; statuses: ApplicationStatus[] }

const STAFF_TABS: Tab[] = [
  { key: 'open', label: 'Needs a decision', statuses: ['SUBMITTED', 'PENDING_SECOND_APPROVAL'] },
  { key: 'second', label: 'Second approval', statuses: ['PENDING_SECOND_APPROVAL'] },
  { key: 'approved', label: 'Approved', statuses: ['APPROVED'] },
  { key: 'declined', label: 'Declined', statuses: ['DECLINED'] },
  { key: 'all', label: 'All', statuses: [] },
]

const PAGE_SIZE = 20

/** Borrowers: their applications. Officers and admins: the queue, with status tabs. */
export function ApplicationsPage() {
  const { user } = useSession()
  const staff = user?.role !== 'BORROWER'
  const [params, setParams] = useSearchParams()
  const tab = STAFF_TABS.find((t) => t.key === params.get('tab')) ?? STAFF_TABS[0]
  const q = staff ? (params.get('q') ?? '') : ''
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0)
  const statuses = staff ? tab.statuses : []

  const list = useLoad(() => applications.list(statuses, q, page, PAGE_SIZE), `${user?.id}:${tab.key}:${q}:${page}`)
  const counts = useLoad<StatusCount[]>(() => (staff ? applications.counts() : Promise.resolve([])), `${user?.id}:${staff}`)

  const countFor = (t: Tab) => {
    if (!counts.data) return null
    const relevant = counts.data.filter((c) => t.statuses.length === 0 || t.statuses.includes(c.status))
    return relevant.reduce((sum, c) => sum + c.count, 0)
  }

  /** A page of a tab, keeping the search. */
  const query = (toPage: number, key = tab.key, name = q): Record<string, string> => ({
    tab: key,
    ...(name && { q: name }),
    ...(toPage > 0 && { page: String(toPage) }),
  })

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-3xl font-semibold">{staff ? 'Application queue' : 'My applications'}</h1>
          <p className="text-sm text-muted-foreground">
            {staff
              ? `You can approve up to ${money(user?.approvalLimit)} alone. Larger amounts need a second approver.`
              : 'Drafts save as you type. Submitted applications go to a loan officer.'}
          </p>
        </div>
        {!staff && (
          <Link to="/app/apply" className={buttonVariants({ variant: 'brand' })}>
            <Plus aria-hidden="true" /> New application
          </Link>
        )}
      </header>

      {staff && (
        <nav aria-label="Filter by status" className="-mx-4 overflow-x-auto px-4 sm:mx-0 sm:px-0">
          <ul className="flex gap-1 border-b">
            {STAFF_TABS.map((t) => {
              const count = countFor(t)
              const active = t.key === tab.key
              return (
                <li key={t.key}>
                  <Link
                    to={`?${new URLSearchParams(query(0, t.key))}`}
                    aria-current={active ? 'page' : undefined}
                    className={cn(
                      '-mb-px flex items-center gap-2 border-b-2 px-3 py-2 text-sm whitespace-nowrap',
                      active ? 'border-brand font-medium' : 'border-transparent text-muted-foreground hover:text-foreground',
                    )}
                  >
                    {t.label}
                    {count != null && <span className="rounded-full bg-muted px-1.5 font-mono text-xs">{count}</span>}
                  </Link>
                </li>
              )
            })}
          </ul>
        </nav>
      )}

      {staff && (
        <SearchBox label="Find a borrower" value={q} onSearch={(name) => setParams(query(0, tab.key, name), { replace: true })} />
      )}

      {list.error ? (
        <LoadError error={list.error} onRetry={list.reload} />
      ) : !list.data ? (
        <LoadingBlock rows={4} label="Loading applications" />
      ) : list.data.items.length === 0 ? (
        staff ? (
          <EmptyState title="Nothing here">{q ? `No borrower here matches “${q}”. Try the All tab.` : 'No applications with this status right now.'}</EmptyState>
        ) : (
          <EmptyState
            title="No applications yet"
            action={
              <Link to="/app/apply" className={buttonVariants({ variant: 'brand' })}>
                Start an application
              </Link>
            }
          >
            Pick a product, choose an amount and see your payment, APR and schedule before you submit.
          </EmptyState>
        )
      ) : (
        <>
          <ApplicationList items={list.data.items} staff={staff} />
          {list.data.totalPages > 1 && (
            <nav aria-label="Pages" className="flex items-center justify-between text-sm">
              <span className="text-muted-foreground">
                Page {page + 1} of {list.data.totalPages} · {list.data.totalItems} applications
              </span>
              <span className="flex gap-2">
                <PageLink disabled={page === 0} onClick={() => setParams(query(page - 1))}>
                  Previous
                </PageLink>
                <PageLink disabled={page + 1 >= list.data.totalPages} onClick={() => setParams(query(page + 1))}>
                  Next
                </PageLink>
              </span>
            </nav>
          )}
        </>
      )}
    </div>
  )
}

function PageLink({ disabled, onClick, children }: { disabled: boolean; onClick: () => void; children: string }) {
  return (
    <button type="button" disabled={disabled} onClick={onClick} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
      {children}
    </button>
  )
}

function href(item: ApplicationSummary) {
  return item.status === 'DRAFT' ? `/app/apply/${item.id}` : `/app/applications/${item.id}`
}

function ApplicationList({ items, staff }: { items: ApplicationSummary[]; staff: boolean }) {
  return (
    <>
      <div className="hidden overflow-hidden rounded-xl border bg-card md:block">
        <table className="w-full text-sm">
          <thead className="bg-muted/50 text-left text-xs text-muted-foreground">
            <tr>
              <th scope="col" className="px-4 py-2 font-medium">#</th>
              {staff && <th scope="col" className="px-4 py-2 font-medium">Borrower</th>}
              <th scope="col" className="px-4 py-2 font-medium">Product</th>
              <th scope="col" className="px-4 py-2 text-right font-medium">Amount</th>
              <th scope="col" className="px-4 py-2 font-medium">Term</th>
              <th scope="col" className="px-4 py-2 font-medium">DTI</th>
              <th scope="col" className="px-4 py-2 font-medium">Status</th>
              <th scope="col" className="px-4 py-2 font-medium">Updated</th>
            </tr>
          </thead>
          <tbody>
            {items.map((item) => (
              <tr key={item.id} className="relative border-t hover:bg-muted/40">
                <td className="px-4 py-3 font-mono text-muted-foreground">
                  <Link to={href(item)} className="after:absolute after:inset-0 focus-visible:outline-none">
                    {item.id}
                    <span className="sr-only">, open application</span>
                  </Link>
                </td>
                {staff && <td className="px-4 py-3 font-medium">{item.borrowerName}</td>}
                <td className="px-4 py-3">{item.productName}</td>
                <td className="px-4 py-3 text-right font-mono">{money(item.amount)}</td>
                <td className="px-4 py-3">{item.termCount ? `${item.termCount} ${frequencyWord(item.frequency, item.termCount)}` : '—'}</td>
                <td className="px-4 py-3">{item.dtiBand && item.dtiPercent != null ? <DtiBadge band={item.dtiBand} value={item.dtiPercent} /> : '—'}</td>
                <td className="px-4 py-3">
                  <StatusChip status={item.status} />
                </td>
                <td className="px-4 py-3 text-muted-foreground">{ago(item.updatedAt)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <ul className="space-y-3 md:hidden">
        {items.map((item) => (
          <li key={item.id}>
            <Link to={href(item)} className="block rounded-xl border bg-card p-4 hover:border-foreground/30">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <p className="font-medium">{staff ? item.borrowerName : item.productName}</p>
                  <p className="text-sm text-muted-foreground">
                    #{item.id}
                    {staff && ` · ${item.productName}`}
                  </p>
                </div>
                <StatusChip status={item.status} />
              </div>
              <div className="mt-3 flex items-center justify-between text-sm">
                <span className="font-mono font-medium">{money(item.amount)}</span>
                <span className="flex items-center gap-2 text-muted-foreground">
                  {item.dtiBand && item.dtiPercent != null && <DtiBadge band={item.dtiBand} value={item.dtiPercent} />}
                  {ago(item.updatedAt)}
                </span>
              </div>
            </Link>
          </li>
        ))}
      </ul>
    </>
  )
}
