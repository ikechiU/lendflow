import type { ReactNode } from 'react'
import { Logo } from '@/components/Logo'
import { resetTimeMountain } from '@/lib/resetTime'

/** Centered card for sign-in and sign-up, with a short pitch beside it on wide screens. */
export function AuthLayout({ title, subtitle, children }: { title: string; subtitle: string; children: ReactNode }) {
  return (
    <div className="grid min-h-dvh lg:grid-cols-[1fr_1.1fr]">
      <aside className="hidden flex-col justify-between bg-primary p-10 text-primary-foreground lg:flex">
        <Logo className="text-primary-foreground" />
        <div className="space-y-4">
          <p className="font-heading text-3xl leading-tight">
            Apply, approve and collect, with money math you can check.
          </p>
          <p className="max-w-md text-primary-foreground/75">
            Flat and reducing-balance schedules, actuarial APR, maker-checker approvals and Stripe repayments, all
            in one demo you can click through in three minutes.
          </p>
        </div>
        <p className="text-sm text-primary-foreground/60">Demo data only. Resets daily at {resetTimeMountain()}.</p>
      </aside>
      <main className="flex items-center justify-center px-4 py-10 sm:px-8">
        <div className="w-full max-w-md space-y-6">
          <Logo className="lg:hidden" />
          <header className="space-y-1">
            <h1 className="text-3xl font-semibold">{title}</h1>
            <p className="text-muted-foreground">{subtitle}</p>
          </header>
          {children}
        </div>
      </main>
    </div>
  )
}
