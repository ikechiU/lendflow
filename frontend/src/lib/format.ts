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

const mediumDate = new Intl.DateTimeFormat('en-US', { year: 'numeric', month: 'short', day: 'numeric' })

/** Jan 15, 2027 from an ISO date or date-time. No date library: the landing page uses this. */
export function day(iso: string | null | undefined): string {
  if (!iso) return '—'
  // A bare date is that calendar day wherever the reader is; new Date() alone would take it as UTC.
  return mediumDate.format(new Date(iso.length === 10 ? `${iso}T00:00:00` : iso))
}

/** 2027-01-15: today, or another moment, on the reader's own calendar. */
export function isoDate(date = new Date()): string {
  const two = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}`
}
