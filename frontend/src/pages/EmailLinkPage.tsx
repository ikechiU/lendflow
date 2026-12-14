import { useEffect, useState } from 'react'
import { CircleCheck, TriangleAlert } from 'lucide-react'
import { Link, useSearchParams } from 'react-router'
import { ApiError } from '@/auth/session'
import { Logo } from '@/components/Logo'
import { buttonVariants } from '@/components/ui/button-variants'
import { email } from '@/notify/api'

type Mode = 'confirm' | 'unsubscribe'

const COPY: Record<Mode, { working: string; title: string }> = {
  confirm: { working: 'Confirming your address…', title: 'Email confirmed' },
  unsubscribe: { working: 'Unsubscribing…', title: 'Unsubscribed' },
}

/** Where the links in LendFlow's emails land. Works signed in or not: the token is the credential. */
export function EmailLinkPage({ mode }: { mode: Mode }) {
  const [params] = useSearchParams()
  const token = params.get('token')
  const [result, setResult] = useState<{ ok: boolean; text: string; email?: string } | null>(
    token ? null : { ok: false, text: 'This link is incomplete. Open it straight from the email.' },
  )

  useEffect(() => {
    if (!token) return
    let live = true
    ;(mode === 'confirm' ? email.confirm(token) : email.unsubscribe(token)).then(
      (r) => live && setResult({ ok: true, text: r.message, email: r.email }),
      (e: unknown) => live && setResult({ ok: false, text: e instanceof ApiError ? e.message : 'That didn’t work. Try the link again.' }),
    )
    return () => {
      live = false
    }
  }, [mode, token])

  return (
    <div className="flex min-h-svh flex-col items-center justify-center gap-6 px-4 text-center">
      <Logo />
      <div className="max-w-md space-y-2" aria-live="polite">
        {!result ? (
          <p className="text-muted-foreground">{COPY[mode].working}</p>
        ) : result.ok ? (
          <>
            <h1 className="flex items-center justify-center gap-2 text-2xl font-semibold">
              <CircleCheck className="size-6 text-brand" aria-hidden="true" />
              {COPY[mode].title}
            </h1>
            {result.email && <p className="font-medium">{result.email}</p>}
            <p className="text-muted-foreground">{result.text}</p>
          </>
        ) : (
          <>
            <h1 className="flex items-center justify-center gap-2 text-2xl font-semibold">
              <TriangleAlert className="size-6 text-warning-foreground" aria-hidden="true" />
              That link didn’t work
            </h1>
            <p className="text-muted-foreground">{result.text}</p>
          </>
        )}
      </div>
      <Link to="/app" className={buttonVariants({ variant: 'outline' })}>
        Go to LendFlow
      </Link>
    </div>
  )
}
