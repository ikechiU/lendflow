import { useState } from 'react'
import { LogOut } from 'lucide-react'
import { Outlet, useNavigate } from 'react-router'
import type { Me } from '@/api/types'
import { roleLabel } from '@/auth/roles'
import { logout } from '@/auth/session'
import { Logo } from '@/components/Logo'
import { Button } from '@/components/ui/button'
import { DemoBanner } from './DemoBanner'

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
          <Logo to="/app" />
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
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-4 py-8 sm:px-6">
        <Outlet />
      </main>
    </div>
  )
}
