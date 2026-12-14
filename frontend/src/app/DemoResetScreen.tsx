import { RotateCcw } from 'lucide-react'
import { useNavigate } from 'react-router'
import { DemoLoginButtons } from '@/auth/DemoLoginButtons'
import { Logo } from '@/components/Logo'
import { resetTimeMountain } from '@/lib/resetTime'

/** Shown when the access token belongs to a user that a demo reset deleted. */
export function DemoResetScreen() {
  const navigate = useNavigate()
  return (
    <main className="flex min-h-dvh items-center justify-center px-4 py-10">
      <div className="w-full max-w-md space-y-6">
        <Logo />
        <div className="space-y-2">
          <span className="inline-flex size-10 items-center justify-center rounded-md bg-accent">
            <RotateCcw aria-hidden="true" className="size-5" />
          </span>
          <h1 className="text-3xl font-semibold">The demo was reset</h1>
          <p className="text-muted-foreground">
            The demo data is wiped and reseeded every day at {resetTimeMountain()}, and whenever an admin returns the time
            machine to today. Your changes are gone, but you can jump straight back in.
          </p>
        </div>
        <DemoLoginButtons onSignedIn={() => navigate('/app', { replace: true })} />
      </div>
    </main>
  )
}
