import { useState } from 'react'
import { FastForward, RotateCcw } from 'lucide-react'
import { ApiError, applyAuthResponse } from '@/auth/session'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { demoApi } from '@/demo/api'
import { setDemoClock, useDemoClock } from '@/demo/clock'
import { day } from '@/lib/format'
import { summary } from '@/loans/servicingSummary'

const JUMPS = [
  { days: 1, label: '+1 day' },
  { days: 7, label: '+1 week' },
  { days: 30, label: '+30 days' },
  { days: 90, label: '+90 days' },
]

/**
 * The admin's time machine. A jump moves the business date forward and runs servicing for the new
 * date, so payments go overdue and late fees apply straight away. Return to today wipes and reseeds the
 * demo for everyone, then carries on as the new demo admin.
 */
export function TimeMachinePanel() {
  const clock = useDemoClock(undefined)
  const [busy, setBusy] = useState<number | 'reset' | null>(null)
  const [confirming, setConfirming] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  async function jump(days: number) {
    setBusy(days)
    setError(null)
    setMessage(null)
    try {
      const result = await demoApi.travel(days)
      setDemoClock(result.clock)
      setMessage(
        `Moved to ${day(result.clock.today)}. ` +
          (result.servicing ? `Servicing: ${summary(result.servicing)}.` : 'Servicing was already running; it catches up next run.'),
      )
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t move the date. Try again.')
    } finally {
      setBusy(null)
    }
  }

  async function reset() {
    setBusy('reset')
    setError(null)
    setMessage(null)
    try {
      const session = await demoApi.reset()
      setConfirming(false)
      // Switch to the new admin straight away: the old one no longer exists, so any request with the
      // old token would land on the "demo was reset" screen. The banner reloads the date for the new
      // user, and pages keyed on the user id reload too.
      applyAuthResponse(session)
      setMessage('The demo was reset to today with fresh data. Everyone else signed in sees the reset screen.')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t reset the demo. Try again.')
    } finally {
      setBusy(null)
    }
  }

  const ahead = clock?.offsetDays ?? 0
  return (
    <Card className="space-y-4 p-6">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">Time machine</h2>
        <p className="text-sm text-muted-foreground">
          Move the business date forward and the daily servicing job runs for the new date, so payments go overdue
          and late fees apply.
        </p>
      </div>
      <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-1 text-sm">
        <dt className="text-muted-foreground">Business date</dt>
        <dd className="font-medium">
          {clock ? day(clock.today) : '…'}
          {ahead > 0 && <span className="ml-2 text-muted-foreground">({ahead} {ahead === 1 ? 'day' : 'days'} ahead)</span>}
        </dd>
        <dt className="text-muted-foreground">Real date</dt>
        <dd>{clock ? day(clock.realToday) : '…'}</dd>
      </dl>
      <div className="flex flex-wrap gap-2">
        {JUMPS.map(({ days, label }) => (
          <Button key={days} variant="outline" size="sm" disabled={busy !== null} onClick={() => void jump(days)}>
            <FastForward aria-hidden="true" className={busy === days ? 'animate-pulse' : undefined} />
            {label}
          </Button>
        ))}
        {!confirming && (
          <Button variant="outline" size="sm" disabled={busy !== null} onClick={() => setConfirming(true)}>
            <RotateCcw aria-hidden="true" />
            {ahead > 0 ? 'Return to today' : 'Reset the demo'}
          </Button>
        )}
      </div>
      {confirming && (
        <Alert tone="warning" className="space-y-3">
          <p>
            This puts the date back to today and resets the whole demo: every application, loan and payment, and every
            registered account, is replaced with fresh demo data. Anyone signed in sees the reset screen.
          </p>
          <div className="flex gap-2">
            <Button size="sm" disabled={busy !== null} onClick={() => void reset()}>
              {busy === 'reset' ? 'Resetting…' : ahead > 0 ? 'Return to today and reset' : 'Reset the demo'}
            </Button>
            <Button size="sm" variant="outline" disabled={busy !== null} onClick={() => setConfirming(false)}>
              Cancel
            </Button>
          </div>
        </Alert>
      )}
      {message && (
        <p role="status" className="text-sm">
          {message}
        </p>
      )}
      {error && <Alert tone="error">{error}</Alert>}
    </Card>
  )
}
