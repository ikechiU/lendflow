import { useEffect, useState, type FormEvent } from 'react'
import { Bell, BellOff, CircleCheck, Mail } from 'lucide-react'
import { Link } from 'react-router'
import type { EmailStatus } from '@/api/types'
import { ApiError } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { FormField } from '@/components/FormField'
import { EmptyState, LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { day } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'
import { cn } from '@/lib/utils'
import { email, notifications } from '@/notify/api'
import { browserNotificationsSupported, setOutbox } from '@/notify/inbox'

/** The borrower's Outbox: every payment reminder, and where else reminders go. */
export function InboxPage() {
  const { user } = useSession()
  const load = useLoad(() => notifications.outbox(), `${user?.id}:inbox`)
  const outbox = load.data

  // Opening the Inbox marks everything read. The list keeps the copy loaded on arrival, so what was
  // unread then stays highlighted for this visit.
  useEffect(() => {
    if (outbox && outbox.unread > 0) notifications.markRead().then(setOutbox, () => undefined)
  }, [outbox])

  return (
    <div className="space-y-8">
      <header className="space-y-1">
        <h1 className="text-2xl font-semibold">Inbox</h1>
        <p className="text-muted-foreground">Payment reminders, three days before a payment is due and on the day.</p>
      </header>
      <div className="grid gap-8 lg:grid-cols-[1fr_22rem]">
        <section aria-label="Reminders" className="space-y-3">
          {load.error ? (
            <LoadError error={load.error} onRetry={load.reload} />
          ) : !outbox ? (
            <LoadingBlock rows={3} label="Loading reminders" />
          ) : outbox.items.length === 0 ? (
            <EmptyState title="No reminders yet">
              {user?.demo
                ? 'Reminders appear as payments come due. An admin can move the demo’s time machine forward to see them.'
                : 'Reminders appear here three days before each payment is due.'}
            </EmptyState>
          ) : (
            <ol className="space-y-3">
              {outbox.items.map((n) => (
                <li key={n.id}>
                  <Card className={cn('space-y-1 p-4', !n.read && 'border-brand/50')}>
                    <div className="flex items-start justify-between gap-3">
                      <p className="font-medium">
                        {!n.read && <span className="sr-only">New: </span>}
                        {n.title}
                      </p>
                      <span className="shrink-0 text-xs text-muted-foreground" title={day(n.businessDate)}>
                        {day(n.businessDate)}
                      </span>
                    </div>
                    <p className="text-sm text-muted-foreground">{n.body}</p>
                    {n.loanId && (
                      <Link to={`/app/loans/${n.loanId}`} className="inline-block text-sm font-medium text-brand underline-offset-4 hover:underline">
                        Open loan #{n.loanId}
                      </Link>
                    )}
                  </Card>
                </li>
              ))}
            </ol>
          )}
        </section>
        <aside className="space-y-6">
          <BrowserReminders />
          <EmailReminders />
        </aside>
      </div>
    </div>
  )
}

function BrowserReminders() {
  const supported = browserNotificationsSupported()
  const [permission, setPermission] = useState(() => (supported ? Notification.permission : 'denied'))

  async function enable() {
    setPermission(await Notification.requestPermission())
  }

  return (
    <Card className="space-y-3 p-5">
      <h2 className="flex items-center gap-2 text-lg font-semibold">
        <Bell className="size-4" aria-hidden="true" />
        Browser notifications
      </h2>
      {!supported ? (
        <p className="text-sm text-muted-foreground">This browser doesn’t support notifications.</p>
      ) : permission === 'granted' ? (
        <p className="flex items-start gap-2 text-sm">
          <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
          On. New reminders pop up while LendFlow is open in a tab.
        </p>
      ) : permission === 'denied' ? (
        <p className="flex items-start gap-2 text-sm text-muted-foreground">
          <BellOff className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          Blocked for this site. Allow notifications in your browser’s site settings to turn them on.
        </p>
      ) : (
        <>
          <p className="text-sm text-muted-foreground">
            Get a notification when a reminder arrives, while LendFlow is open in a tab. No email needed.
          </p>
          <Button variant="outline" className="w-full" onClick={() => void enable()}>
            Turn on notifications
          </Button>
        </>
      )}
    </Card>
  )
}

function EmailReminders() {
  const { user } = useSession()
  const load = useLoad(() => email.status(), `${user?.id}:email`)
  const status = load.data
  return (
    <Card className="space-y-3 p-5">
      <h2 className="flex items-center gap-2 text-lg font-semibold">
        <Mail className="size-4" aria-hidden="true" />
        Email reminders
      </h2>
      {load.error ? (
        <LoadError error={load.error} onRetry={load.reload} />
      ) : !status ? (
        <LoadingBlock rows={2} label="Loading email settings" />
      ) : status.demo ? (
        <VisitorSignup />
      ) : (
        <AccountEmail status={status} onChange={load.set} />
      )}
    </Card>
  )
}

function VisitorSignup() {
  const [address, setAddress] = useState('')
  const [busy, setBusy] = useState(false)
  const [done, setDone] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      setDone((await email.subscribe(address.trim())).message)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Couldn’t sign up. Try again.')
    } finally {
      setBusy(false)
    }
  }

  if (done) {
    return (
      <Alert tone="info" className="flex items-start gap-2">
        <CircleCheck className="mt-0.5 size-4 shrink-0 text-brand" aria-hidden="true" />
        {done}
      </Alert>
    )
  }
  return (
    <form className="space-y-3" onSubmit={(e) => void submit(e)}>
      <p className="text-sm text-muted-foreground">
        This demo account is shared, so reminders can go to your own address instead. We send one confirmation
        email first; nothing else arrives unless you click its link.
      </p>
      <FormField
        label="Your email"
        type="email"
        autoComplete="email"
        required
        value={address}
        onChange={(e) => setAddress(e.target.value)}
        hint="The only real detail this demo asks for. It’s deleted at the daily reset, and every reminder has an unsubscribe link."
        error={error ?? undefined}
      />
      <Button type="submit" variant="brand" className="w-full" disabled={busy}>
        {busy ? 'Sending…' : 'Email me reminders'}
      </Button>
    </form>
  )
}

function AccountEmail({ status, onChange }: { status: EmailStatus; onChange: (s: EmailStatus) => void }) {
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<{ tone: 'info' | 'error'; text: string } | null>(null)

  async function run(action: () => Promise<EmailStatus>, success: string) {
    setBusy(true)
    setMessage(null)
    try {
      onChange(await action())
      setMessage({ tone: 'info', text: success })
    } catch (err) {
      setMessage({ tone: 'error', text: err instanceof ApiError ? err.message : 'That didn’t work. Try again.' })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-3">
      <p className="text-sm">
        <span className="text-muted-foreground">Sent to </span>
        <span className="font-medium break-all">{status.email}</span>
      </p>
      {!status.confirmed ? (
        <>
          <Alert tone="warning">Confirm your address to get reminders by email. Check your inbox for our email.</Alert>
          <Button variant="outline" className="w-full" disabled={busy} onClick={() => void run(email.resend, 'Sent. Check your inbox and spam folder.')}>
            Send the confirmation email again
          </Button>
        </>
      ) : (
        <Button
          variant="outline"
          className="w-full"
          disabled={busy}
          onClick={() =>
            void run(
              () => email.setReminders(!status.remindersOn),
              status.remindersOn ? 'Email reminders are off.' : 'Email reminders are on.',
            )
          }
        >
          {status.remindersOn ? 'Turn off email reminders' : 'Turn on email reminders'}
        </Button>
      )}
      {message && <Alert tone={message.tone}>{message.text}</Alert>}
    </div>
  )
}
