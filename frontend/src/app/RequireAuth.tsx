import { Navigate, useLocation } from 'react-router'
import { useSession } from '@/auth/useSession'
import { AppShell } from './AppShell'
import { DemoResetScreen } from './DemoResetScreen'

/** Gate for /app: waits for the session to restore, then shows the app or sends to sign-in. */
export function RequireAuth() {
  const session = useSession()
  const location = useLocation()

  if (session.status === 'loading') {
    return (
      <div className="flex min-h-dvh items-center justify-center" aria-busy="true">
        <p className="text-sm text-muted-foreground">Loading your session…</p>
      </div>
    )
  }
  if (session.status === 'demoReset') {
    return <DemoResetScreen />
  }
  if (session.status === 'signedOut' || !session.user) {
    const next = encodeURIComponent(location.pathname + location.search)
    return <Navigate to={`/login?next=${next}`} replace />
  }
  return <AppShell user={session.user} />
}
