import { useState } from 'react'
import type { Role } from '@/api/types'
import { ROLES } from '@/auth/roles'
import { demoLogin } from '@/auth/session'
import { cn } from '@/lib/utils'

/**
 * Switches between the three demo accounts without signing out. Each switch is a demo-login, so
 * the token, role and approval limit all change together, in every open tab.
 */
export function RoleSwitcher({ current }: { current: Role }) {
  const [pending, setPending] = useState<Role | null>(null)
  const [failed, setFailed] = useState(false)

  async function switchTo(role: Role) {
    if (role === current) return
    setPending(role)
    setFailed(false)
    try {
      await demoLogin(role)
    } catch {
      setFailed(true)
    } finally {
      setPending(null)
    }
  }

  return (
    <div className="flex items-center gap-2">
      <span id="role-switcher-label" className="hidden text-xs sm:inline">
        View as
      </span>
      <div role="group" aria-labelledby="role-switcher-label" className="flex rounded-md bg-primary-foreground/10 p-0.5">
        {ROLES.map(({ role, label }) => (
          <button
            key={role}
            type="button"
            aria-pressed={role === current}
            disabled={pending !== null}
            onClick={() => void switchTo(role)}
            className={cn(
              'rounded px-2.5 py-1 text-xs font-medium transition-colors',
              role === current ? 'bg-accent text-accent-foreground' : 'text-primary-foreground/80 hover:text-primary-foreground',
              pending === role && 'animate-pulse',
            )}
          >
            {label}
          </button>
        ))}
      </div>
      {failed && (
        <span role="alert" className="text-xs text-accent">
          Couldn&rsquo;t switch. Try again.
        </span>
      )}
    </div>
  )
}
