import type { Me } from '@/api/types'
import { RoleSwitcher } from './RoleSwitcher'

/**
 * Always on top in the demo: what this is, the reset rule, and, for the demo accounts only, the role
 * switcher. A registered user has no switcher, so a stray click can't swap their session for Jordan's.
 */
export function DemoBanner({ user }: { user: Me }) {
  return (
    <div className="bg-primary text-primary-foreground">
      <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-x-4 gap-y-2 px-4 py-2 text-xs sm:px-6">
        <p>
          <span className="mr-2 rounded bg-accent px-1.5 py-0.5 font-semibold text-accent-foreground">DEMO</span>
          Resets nightly at 03:00 UTC. Don&rsquo;t enter real personal data.
        </p>
        {user.demo ? (
          <RoleSwitcher current={user.role} />
        ) : (
          <p className="text-primary-foreground/80">Sign out to try the demo roles.</p>
        )}
      </div>
    </div>
  )
}
