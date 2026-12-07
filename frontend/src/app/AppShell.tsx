import { useState } from 'react'
import { LogOut } from 'lucide-react'
import { NavLink, Outlet, useNavigate } from 'react-router'
import type { Me } from '@/api/types'
import { roleLabel } from '@/auth/roles'
import { logout } from '@/auth/session'
import { Logo } from '@/components/Logo'
import { Button } from '@/components/ui/button'
import { cn } from '@/lib/utils'
import { DemoBanner } from './DemoBanner'

const NAV: Record<Me['role'], { to: string; label: string; end?: boolean }[]> = {
  BORROWER: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/loans', label: 'My loans' },
    { to: '/app/applications', label: 'My applications' },
    { to: '/app/apply', label: 'Apply' },
  ],
  LOAN_OFFICER: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/applications', label: 'Queue' },
    { to: '/app/loans', label: 'Loans' },
  ],
  ADMIN: [
    { to: '/app', label: 'Home', end: true },
    { to: '/app/applications', label: 'Queue' },
    { to: '/app/loans', label: 'Loans' },
    { to: '/app/products', label: 'Products' },
  ],
}

export function AppShell({ user }: { user: Me }) {
  const navigate = useNavigate()
  const [signingOut, setSigningOut] = useState(false)

  async function signOut() {
    setSigningOut(true)
    try {
      await logout()
    } finally {
      navigate('/login', { replace: true })
    }
  }

  return (
    <div className="flex min-h-dvh flex-col">
      <DemoBanner role={user.role} />
      <header className="border-b bg-card">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-4 py-3 sm:px-6">
          <div className="flex min-w-0 items-center gap-6">
            <Logo to="/app" />
            <nav aria-label="Main" className="hidden md:block">
              <NavItems role={user.role} />
            </nav>
          </div>
          <div className="flex items-center gap-3">
            <div className="hidden text-right text-sm sm:block">
              <p className="font-medium">{user.fullName}</p>
              <p className="text-muted-foreground">{roleLabel(user.role)}</p>
            </div>
            <Button variant="outline" size="sm" onClick={() => void signOut()} disabled={signingOut}>
              <LogOut aria-hidden="true" />
              Sign out
            </Button>
          </div>
        </div>
        <nav aria-label="Main" className="border-t px-4 md:hidden">
          <NavItems role={user.role} />
        </nav>
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-8 sm:px-6">
        <Outlet />
      </main>
    </div>
  )
}

function NavItems({ role }: { role: Me['role'] }) {
  return (
    <ul className="flex gap-1 overflow-x-auto">
      {NAV[role].map((item) => (
        <li key={item.to}>
          <NavLink
            to={item.to}
            end={item.end}
            className={({ isActive }) =>
              cn(
                'block rounded-md px-3 py-2 text-sm whitespace-nowrap',
                isActive ? 'bg-muted font-medium' : 'text-muted-foreground hover:text-foreground',
              )
            }
          >
            {item.label}
          </NavLink>
        </li>
      ))}
    </ul>
  )
}
