/** "2027-01" → "Jan 2027" */
export function monthLabel(month: string): string {
  const [y, m] = month.split('-').map(Number)
  return new Date(Date.UTC(y, m - 1, 1)).toLocaleDateString('en-US', { month: 'short', year: 'numeric', timeZone: 'UTC' })
}

/** 0.1234 → "12.3%" */
export function ratio(value: number): string {
  return `${(value * 100).toFixed(1)}%`
}

export const BUCKET_LABELS: Record<string, string> = {
  CURRENT: 'Current',
  D1_30: '1–30 days',
  D31_60: '31–60 days',
  D61_90: '61–90 days',
  D90_PLUS: '90+ days',
}

/** Collected as a share of what fell due; null when nothing was due. */
export function collectionRate(due: number, collected: number): number | null {
  return due > 0 ? collected / due : null
}
