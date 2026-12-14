import type { ServicingRun } from '@/api/types'
import { money } from '@/lib/format'

/** "2 newly overdue, 1 late fee ($15.11)" */
export function summary(run: ServicingRun): string {
  if (run.status === 'RUNNING') return 'running now'
  if (run.status === 'FAILED') return 'failed; the next run retries'
  const parts = [
    `${run.installmentsOverdue} newly overdue`,
    `${run.lateFees} late ${run.lateFees === 1 ? 'fee' : 'fees'}${run.lateFees ? ` (${money(run.lateFeeTotal)})` : ''}`,
  ]
  if (run.loansFailed) parts.push(`${run.loansFailed} failed`)
  return parts.join(', ')
}
