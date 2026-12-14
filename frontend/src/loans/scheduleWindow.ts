/** Schedules up to a year of monthly payments are short enough to show whole. */
export const SHOW_ALL_UP_TO = 12
const WINDOW = 8

/**
 * Which installments a long schedule shows before it is expanded: a window starting two before the
 * oldest unpaid one, so recent payments stay in view. Everything above the window is already paid.
 */
export function scheduleWindow<T extends { status: string }>(all: T[], expanded: boolean) {
  const collapsible = all.length > SHOW_ALL_UP_TO
  if (expanded || !collapsible) return { rows: all, before: 0, after: 0, collapsible }
  const firstUnpaid = all.findIndex((r) => r.status !== 'PAID')
  const start = firstUnpaid < 0 ? Math.max(0, all.length - WINDOW) : Math.max(0, firstUnpaid - 2)
  const rows = all.slice(start, start + WINDOW)
  return { rows, before: start, after: all.length - start - rows.length, collapsible }
}
