/** The demo resets daily at 10:00 UTC (11:00 GMT+1); the backend owns the schedule. */
const RESET_UTC_HOUR = 10

const mountain = new Intl.DateTimeFormat('en-US', {
  timeZone: 'America/Denver',
  hour: 'numeric',
  minute: '2-digit',
  timeZoneName: 'short',
})

/**
 * The daily reset in Mountain Time: "4:00 AM MDT" in summer, "3:00 AM MST" in winter. Pass the
 * server's next reset when known; otherwise today's 10:00 UTC is used.
 */
export function resetTimeMountain(at?: string | Date, now: Date = new Date()): string {
  const instant =
    at === undefined
      ? new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), now.getUTCDate(), RESET_UTC_HOUR))
      : new Date(at)
  return mountain.format(instant)
}
