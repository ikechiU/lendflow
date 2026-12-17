import { format, formatDistanceToNowStrict, parseISO } from 'date-fns'

/** Jan 15, 2027, 3:04 PM */
export function dateTime(iso: string | null | undefined): string {
  return iso ? format(parseISO(iso), 'MMM d, yyyy, h:mm a') : '—'
}

/** "3 hours ago" */
export function ago(iso: string | null | undefined): string {
  return iso ? `${formatDistanceToNowStrict(parseISO(iso))} ago` : '—'
}
