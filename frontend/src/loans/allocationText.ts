import type { RepaymentRow } from '@/api/types'
import { money } from '@/lib/format'

/** Up to this many installments are listed one by one; more (a payoff, say) are summed. */
const LIST_UP_TO = 3

/** How a payment was split, in words: per installment, or summed when it reached many. */
export function allocationText(r: Pick<RepaymentRow, 'allocations'>): string {
  const rows = r.allocations
  if (rows.length === 0) return ''
  if (rows.length > LIST_UP_TO) {
    const sum = (pick: (a: (typeof rows)[number]) => number) => rows.reduce((n, a) => n + pick(a), 0)
    const first = rows[0].installmentNumber
    const last = rows[rows.length - 1].installmentNumber
    return `Settled #${first}–#${last}: ${split(sum((a) => a.penalty), sum((a) => a.interest), sum((a) => a.principal))}.`
  }
  const parts = rows.map((a) => `#${a.installmentNumber}: ${split(a.penalty, a.interest, a.principal)}`)
  return `Applied to ${parts.join('; ')}.`
}

function split(penalty: number, interest: number, principal: number): string {
  return [
    penalty > 0 && `${money(penalty)} late fee`,
    interest > 0 && `${money(interest)} interest`,
    principal > 0 && `${money(principal)} principal`,
  ]
    .filter(Boolean)
    .join(', ')
}
