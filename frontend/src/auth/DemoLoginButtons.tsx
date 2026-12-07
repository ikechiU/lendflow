import { useState } from 'react'
import { ArrowRight, Briefcase, LoaderCircle, ShieldCheck, User } from 'lucide-react'
import type { Role } from '@/api/types'
import { ApiError, demoLogin } from '@/auth/session'
import { ROLES } from '@/auth/roles'
import { Alert } from '@/components/ui/alert'
import { cn } from '@/lib/utils'

const ICONS: Record<Role, typeof User> = { BORROWER: User, LOAN_OFFICER: Briefcase, ADMIN: ShieldCheck }

/** The three one-click demo logins. No passwords are shown or needed. */
export function DemoLoginButtons({ onSignedIn }: { onSignedIn: () => void }) {
  const [pending, setPending] = useState<Role | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function signIn(role: Role) {
    setPending(role)
    setError(null)
    try {
      await demoLogin(role)
      onSignedIn()
    } catch (e) {
      setError(e instanceof ApiError && e.status === 429 ? 'Too many sign-ins. Wait a minute and try again.' : 'Could not sign in. Try again.')
    } finally {
      setPending(null)
    }
  }

  return (
    <div className="space-y-3">
      <ul className="space-y-3">
        {ROLES.map(({ role, label, summary }) => {
          const Icon = ICONS[role]
          return (
            <li key={role}>
              <button
                type="button"
                onClick={() => void signIn(role)}
                disabled={pending !== null}
                className={cn(
                  'group flex w-full items-center gap-4 rounded-lg border bg-card p-4 text-left transition-colors',
                  'hover:border-brand hover:bg-muted/60 disabled:opacity-60',
                )}
              >
                <span className="flex size-10 shrink-0 items-center justify-center rounded-md bg-accent text-accent-foreground">
                  <Icon aria-hidden="true" className="size-5" />
                </span>
                <span className="flex-1">
                  <span className="block font-medium">Continue as {label}</span>
                  <span className="block text-sm text-muted-foreground">{summary}</span>
                </span>
                {pending === role ? (
                  <LoaderCircle aria-label="Signing in" className="size-5 animate-spin text-muted-foreground" />
                ) : (
                  <ArrowRight aria-hidden="true" className="size-5 text-muted-foreground transition-transform group-hover:translate-x-0.5" />
                )}
              </button>
            </li>
          )
        })}
      </ul>
      {error && <Alert tone="error">{error}</Alert>}
    </div>
  )
}
