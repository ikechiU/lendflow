import { ApiError } from '@/auth/session'
import { isStaleBuildError } from '@/lib/staleBuild'

/** A page stuck in a loop of errors must not use up the month's quota. */
const MAX_PER_PAGE = 5
/** How Chrome, Firefox and Safari word a dropped connection. */
const OFFLINE = /Failed to fetch|NetworkError when attempting|Load failed/i

let sent = 0

/** Reports a bug to Sentry. Does nothing without a DSN (set when CI builds the image) or on localhost. */
export function reportError(error: unknown): void {
  if (!import.meta.env.VITE_SENTRY_DSN || location.hostname === 'localhost') return
  if (!isBug(error) || sent >= MAX_PER_PAGE) return
  sent++
  import('@/lib/sentry').then(
    (sentry) => sentry.captureException(error),
    () => undefined, // Reporting is best effort: offline or blocked, the app carries on.
  )
}

/** The API's refusals are answers, and the backend reports its own failures. */
export function isBug(error: unknown): boolean {
  return error instanceof Error && !(error instanceof ApiError) && !isStaleBuildError(error) && !OFFLINE.test(error.message)
}

/** Reports errors nothing else caught. */
export function watchErrors(): void {
  window.addEventListener('error', (event) => reportError(event.error))
  window.addEventListener('unhandledrejection', (event) => reportError(event.reason))
}
