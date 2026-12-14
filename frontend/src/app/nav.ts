import type { Role } from '@/api/types'

export type NavItem = { to: string; label: string; end?: boolean }

/** The main menu for each role. Also decides where a role switch lands (see landingAfterSwitch). */
export const NAV: Record<Role, NavItem[]> = {
  BORROWER: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/loans', label: 'My loans' },
    { to: '/app/applications', label: 'My applications' },
    { to: '/app/apply', label: 'Apply' },
    { to: '/app/inbox', label: 'Inbox' },
  ],
  LOAN_OFFICER: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/dashboard', label: 'Dashboard' },
    { to: '/app/applications', label: 'Queue' },
    { to: '/app/loans', label: 'Loans' },
    { to: '/app/collections', label: 'Collections' },
  ],
  ADMIN: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/dashboard', label: 'Dashboard' },
    { to: '/app/applications', label: 'Queue' },
    { to: '/app/loans', label: 'Loans' },
    { to: '/app/collections', label: 'Collections' },
    { to: '/app/products', label: 'Products' },
  ],
}

/**
 * Where to go after switching to `role` from `pathname`, or null to stay put.
 *
 * - A section the new role has no menu entry for (Products as a borrower) goes to Home.
 * - A record page (/app/loans/3) stays for staff, who can open any record, but goes back to its list
 *   for a borrower, who can only open their own.
 */
export function landingAfterSwitch(pathname: string, role: Role): string | null {
  const [, app, section, id] = pathname.split('/')
  if (app !== 'app' || !section) return null
  const list = `/app/${section}`
  if (!NAV[role].some((item) => item.to === list)) return '/app'
  if (id && role === 'BORROWER') return list
  return null
}
