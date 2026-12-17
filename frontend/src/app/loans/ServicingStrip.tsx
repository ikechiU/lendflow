import { useState } from 'react'
import { RefreshCw } from 'lucide-react'
import { ApiError } from '@/auth/session'
import { Button } from '@/components/ui/button'
import { servicing } from '@/loans/api'
import { summary } from '@/loans/servicingSummary'
import { day } from '@/lib/format'
import { ago } from '@/lib/timeText'
import { useLoad } from '@/lib/useLoad'

/**
 * When the daily servicing job (overdue flags and late fees) last ran, and for admins a button to run it now.
 * Running it again is harmless: nothing is marked or charged twice.
 */
export function ServicingStrip({ canRun, onRan }: { canRun: boolean; onRan: () => void }) {
  const runs = useLoad(() => servicing.recent(), 'servicing')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const last = runs.data?.[0]

  async function runNow() {
    setBusy(true)
    setError(null)
    try {
      const run = await servicing.runNow()
      runs.set([run, ...(runs.data ?? [])])
      onRan()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Couldn’t start the run. Try again.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex flex-wrap items-center justify-between gap-3 rounded-lg border bg-card px-4 py-2.5 text-sm" role="status">
      <p className="text-muted-foreground">
        {runs.error ? (
          'Couldn’t load servicing status.'
        ) : !runs.data ? (
          'Checking servicing status…'
        ) : last ? (
          <>
            <span className="font-medium text-foreground">Daily servicing</span> for {day(last.businessDate)} ran{' '}
            {ago(last.finishedAt ?? last.startedAt)}
            {last.startedBy ? ` (started by ${last.startedBy})` : ''}: {summary(last)}.
          </>
        ) : (
          <>
            <span className="font-medium text-foreground">Daily servicing</span> hasn’t run yet. It runs just after
            midnight.
          </>
        )}
        {error && <span className="block text-destructive">{error}</span>}
      </p>
      {canRun && (
        <Button size="sm" variant="outline" onClick={() => void runNow()} disabled={busy}>
          <RefreshCw className={busy ? 'animate-spin' : undefined} aria-hidden="true" />
          {busy ? 'Running…' : 'Run now'}
        </Button>
      )}
    </div>
  )
}
