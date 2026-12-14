import { useEffect, useSyncExternalStore } from 'react'
import type { DemoClock } from '@/api/types'
import { demoApi } from './api'

/**
 * The demo's business date, shared by the banner and the admin's time machine panel so a jump shows
 * everywhere at once. Loaded once per signed-in user; the panel updates it after a jump or reset.
 */
let current: DemoClock | null = null
const listeners = new Set<() => void>()

export function setDemoClock(clock: DemoClock | null) {
  current = clock
  listeners.forEach((l) => l())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

/**
 * The business date, or null until it has loaded (or if it failed). Loads it for `userId`'s session;
 * pass undefined to only read what the banner already loaded.
 */
export function useDemoClock(userId: number | undefined): DemoClock | null {
  const clock = useSyncExternalStore(subscribe, () => current, () => current)
  useEffect(() => {
    if (userId === undefined) return
    let live = true
    demoApi.clock().then(
      (c) => live && setDemoClock(c),
      () => live && setDemoClock(null),
    )
    return () => {
      live = false
    }
  }, [userId])
  return clock
}

/** "11:00 AM GMT+1" in the visitor's own time zone. */
export function resetTime(nextResetAt: string): string {
  return new Intl.DateTimeFormat(undefined, { hour: 'numeric', minute: '2-digit', timeZoneName: 'short' }).format(
    new Date(nextResetAt),
  )
}
