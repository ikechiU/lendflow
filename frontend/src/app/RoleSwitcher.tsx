import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import type { Role } from '@/api/types'
import { ROLES } from '@/auth/roles'
import { ApiError, applyAuthResponse, requestDemoSwitch } from '@/auth/session'
import { cn } from '@/lib/utils'
import { landingAfterSwitch } from './nav'

/**
 * Switches between the three demo accounts without signing out, so the token, role and approval
 * limit all change together, in every open tab. If the new role can't see the current page, it
 * lands on the nearest page it can (see landingAfterSwitch).
 */
export function RoleSwitcher({ current }: { current: Role }) {
  const navigate = useNavigate()
  const location = useLocation()
  const [pending, setPending] = useState<Role | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function switchTo(role: Role) {
    if (role === current) return
    setPending(role)
    setError(null)
    try {
      const response = await requestDemoSwitch(role)
      const target = landingAfterSwitch(location.pathname, role)
      // Wait for the page (routes load lazily) so the new role never renders the old one.
      if (target) await navigate(target, { replace: true })
      applyAuthResponse(response)
    } catch (e) {
      setError(
        e instanceof ApiError && e.status === 429
          ? (e.problem.detail ?? 'Too many switches. Wait a moment and try again.')
          : 'Couldn’t switch. Try again.',
      )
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
      {error && (
        <span role="alert" className="text-xs text-accent">
          {error}
        </span>
      )}
    </div>
  )
}
