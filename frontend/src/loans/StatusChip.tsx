import type { ApplicationStatus, LoanStatus } from '@/api/types'
import { cn } from '@/lib/utils'
import { STATUS_LABELS } from './labels'

/** Fixed colours per status, so a status reads the same on every screen. */
const TONES: Record<ApplicationStatus, string> = {
  DRAFT: 'bg-stone-200 text-stone-800 dark:bg-stone-700 dark:text-stone-100',
  SUBMITTED: 'bg-sky-100 text-sky-900 dark:bg-sky-950 dark:text-sky-200',
  PENDING_SECOND_APPROVAL: 'bg-violet-100 text-violet-900 dark:bg-violet-950 dark:text-violet-200',
  APPROVED: 'bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200',
  DECLINED: 'bg-red-100 text-red-900 dark:bg-red-950 dark:text-red-200',
  WITHDRAWN: 'bg-stone-100 text-stone-600 dark:bg-stone-800 dark:text-stone-300',
  DISBURSED: 'bg-teal-100 text-teal-900 dark:bg-teal-950 dark:text-teal-200',
}

export function StatusChip({ status, className }: { status: ApplicationStatus; className?: string }) {
  return (
    <span className={cn('inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium whitespace-nowrap', TONES[status], className)}>
      {STATUS_LABELS[status]}
    </span>
  )
}

/** Loan status, with overdue shown in orange: overdue is days past due on an active loan, not a status. */
export function LoanStatusChip({ status, daysPastDue, className }: { status: LoanStatus; daysPastDue: number; className?: string }) {
  const overdue = status === 'ACTIVE' && daysPastDue > 0
  const tone = overdue
    ? 'bg-orange-100 text-orange-900 dark:bg-orange-950 dark:text-orange-200'
    : { ACTIVE: 'bg-teal-100 text-teal-900 dark:bg-teal-950 dark:text-teal-200', CLOSED: 'bg-stone-200 text-stone-800 dark:bg-stone-700 dark:text-stone-100', WRITTEN_OFF: 'bg-red-200 text-red-950 dark:bg-red-900 dark:text-red-200' }[status]
  const label = overdue ? `Overdue · ${daysPastDue} ${daysPastDue === 1 ? 'day' : 'days'}` : LOAN_LABELS[status]
  return <span className={cn('inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium whitespace-nowrap', tone, className)}>{label}</span>
}

const LOAN_LABELS: Record<LoanStatus, string> = { ACTIVE: 'Active', CLOSED: 'Paid off', WRITTEN_OFF: 'Written off' }
