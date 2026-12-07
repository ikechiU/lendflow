import type { ApplicationStatus } from '@/api/types'
import { cn } from '@/lib/utils'
import { STATUS_LABELS } from './labels'

/** Fixed colours per status, so a status reads the same on every screen. */
const TONES: Record<ApplicationStatus, string> = {
  DRAFT: 'bg-stone-200 text-stone-800',
  SUBMITTED: 'bg-sky-100 text-sky-900',
  PENDING_SECOND_APPROVAL: 'bg-violet-100 text-violet-900',
  APPROVED: 'bg-emerald-100 text-emerald-900',
  DECLINED: 'bg-red-100 text-red-900',
  WITHDRAWN: 'bg-stone-100 text-stone-600',
}

export function StatusChip({ status, className }: { status: ApplicationStatus; className?: string }) {
  return (
    <span className={cn('inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium whitespace-nowrap', TONES[status], className)}>
      {STATUS_LABELS[status]}
    </span>
  )
}
