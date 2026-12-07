import type { Role } from '@/api/types'

export const ROLES: { role: Role; label: string; summary: string }[] = [
  { role: 'BORROWER', label: 'Borrower', summary: 'Price a loan, apply, and repay by card.' },
  { role: 'LOAN_OFFICER', label: 'Loan Officer', summary: 'Review applications and approve up to $10,000.' },
  { role: 'ADMIN', label: 'Admin', summary: 'Second approvals, products, the dashboard and the time machine.' },
]

export function roleLabel(role: Role): string {
  return ROLES.find((r) => r.role === role)?.label ?? role
}
