import { format, formatDistanceToNowStrict, parseISO } from 'date-fns'

const usd = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })
const usdWhole = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 })

/** $1,234.56; an em dash for a missing value. */
export function money(value: number | null | undefined): string {
  return value == null ? '—' : usd.format(value)
}

/** $1,235 without cents, for ranges and limits. */
export function moneyWhole(value: number | null | undefined): string {
  return value == null ? '—' : usdWhole.format(value)
}

/** 12.99%, trimmed to at most `digits` decimals. */
export function percent(value: number | null | undefined, digits = 2): string {
  if (value == null) return '—'
  return `${Number(value.toFixed(digits)).toLocaleString('en-US', { maximumFractionDigits: digits })}%`
}

export function frequencyWord(frequency: 'MONTHLY' | 'WEEKLY', count = 2): string {
  const unit = frequency === 'WEEKLY' ? 'week' : 'month'
  return count === 1 ? unit : `${unit}s`
}

export function installmentWord(frequency: 'MONTHLY' | 'WEEKLY'): string {
  return frequency === 'WEEKLY' ? 'weekly' : 'monthly'
}

/** Jan 15, 2027 from an ISO date or date-time. */
export function day(iso: string | null | undefined): string {
  return iso ? format(parseISO(iso), 'MMM d, yyyy') : '—'
}

/** Jan 15, 2027, 3:04 PM */
export function dateTime(iso: string | null | undefined): string {
  return iso ? format(parseISO(iso), 'MMM d, yyyy, h:mm a') : '—'
}

/** "3 hours ago" */
export function ago(iso: string | null | undefined): string {
  return iso ? `${formatDistanceToNowStrict(parseISO(iso))} ago` : '—'
}
