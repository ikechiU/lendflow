import { useEffect, useSyncExternalStore } from 'react'
import type { NotificationItem, Outbox } from '@/api/types'
import { notifications } from './api'

/** How often a signed-in borrower's Outbox is checked for new reminders. */
export const POLL_MS = 60_000

let current: Outbox | null = null
const listeners = new Set<() => void>()

export function setOutbox(outbox: Outbox | null) {
  current = outbox
  listeners.forEach((l) => l())
}

function subscribe(listener: () => void) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

export function useOutbox(): Outbox | null {
  return useSyncExternalStore(subscribe, () => current, () => current)
}

/** Unread reminders newer than the last one shown as a browser notification. */
export function unseen(items: NotificationItem[], lastShownId: number): NotificationItem[] {
  return items.filter((n) => !n.read && n.id > lastShownId).sort((a, b) => a.id - b.id)
}

const shownKey = (userId: number) => `lendflow:last-browser-notification:${userId}`

export function browserNotificationsSupported(): boolean {
  return typeof window !== 'undefined' && 'Notification' in window
}

/**
 * Shows new reminders as browser notifications when the visitor allowed them. The first load only
 * records where it is, so opening the app never replays old reminders.
 */
function showNew(userId: number, items: NotificationItem[]) {
  const key = shownKey(userId)
  const stored = localStorage.getItem(key)
  const newest = items.reduce((max, n) => Math.max(max, n.id), 0)
  if (stored === null) {
    localStorage.setItem(key, String(newest))
    return
  }
  const fresh = unseen(items, Number(stored))
  if (fresh.length === 0) return
  localStorage.setItem(key, String(newest))
  if (!browserNotificationsSupported() || Notification.permission !== 'granted') return
  for (const n of fresh.slice(-3)) {
    const note = new Notification(n.title, { body: n.body, tag: `lendflow-${n.id}` })
    note.onclick = () => {
      window.focus()
      if (n.loanId) window.location.assign(`/app/loans/${n.loanId}`)
    }
  }
}

/** Keeps the signed-in borrower's Outbox fresh while the app is open. */
export function useOutboxPolling(userId: number | undefined, enabled: boolean) {
  useEffect(() => {
    if (!enabled || userId === undefined) {
      setOutbox(null)
      return
    }
    let live = true
    async function load() {
      try {
        const outbox = await notifications.outbox()
        if (!live) return
        setOutbox(outbox)
        showNew(userId!, outbox.items)
      } catch {
        // A missed poll is harmless; the next one catches up.
      }
    }
    void load()
    const timer = setInterval(() => void load(), POLL_MS)
    return () => {
      live = false
      clearInterval(timer)
    }
  }, [userId, enabled])
}
