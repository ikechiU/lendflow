import type { Dti, DtiBand } from '@/api/types'
import { money, percent } from '@/lib/format'
import { cn } from '@/lib/utils'

const BAND_TEXT: Record<DtiBand, string> = {
  GREEN: 'text-emerald-800 dark:text-emerald-300',
  AMBER: 'text-amber-800 dark:text-amber-300',
  RED: 'text-red-800 dark:text-red-300',
}

const BAND_LABEL: Record<DtiBand, string> = { GREEN: 'Comfortable', AMBER: 'Stretched', RED: 'Over the limit' }

/** The gauge runs from 0 to 60%; anything above sits at the right edge. */
const SCALE_MAX = 60

export function DtiBadge({ band, value }: { band: DtiBand; value: number }) {
  return (
    <span
      className={cn(
        'inline-flex items-center gap-1 rounded-full px-2 py-0.5 font-mono text-xs font-medium',
        band === 'GREEN' && 'bg-emerald-100 text-emerald-900 dark:bg-emerald-950 dark:text-emerald-200',
        band === 'AMBER' && 'bg-amber-100 text-amber-900 dark:bg-amber-950 dark:text-amber-200',
        band === 'RED' && 'bg-red-100 text-red-900 dark:bg-red-950 dark:text-red-200',
      )}
    >
      {percent(value, 1)}
    </span>
  )
}

/** Debt-to-income: a banded bar with a marker, and the sum that produced it. */
export function DtiGauge({ dti, showBreakdown = true }: { dti: Dti; showBreakdown?: boolean }) {
  const at = (value: number) => `${Math.min(value, SCALE_MAX) / SCALE_MAX * 100}%`
  return (
    <div className="space-y-3">
      <div className="flex items-baseline justify-between gap-4">
        <p className="text-sm text-muted-foreground">Debt-to-income</p>
        <p className={cn('text-sm font-medium', BAND_TEXT[dti.band])}>
          <span className="font-mono text-2xl font-semibold">{percent(dti.ratioPercent, 1)}</span> {BAND_LABEL[dti.band]}
        </p>
      </div>
      <div
        role="meter"
        aria-label="Debt-to-income ratio"
        aria-valuemin={0}
        aria-valuemax={SCALE_MAX}
        aria-valuenow={Math.min(dti.ratioPercent, SCALE_MAX)}
        aria-valuetext={`${percent(dti.ratioPercent, 1)}, ${BAND_LABEL[dti.band].toLowerCase()}`}
        className="relative h-3 overflow-hidden rounded-full"
      >
        <div className="absolute inset-y-0 left-0 bg-emerald-300 dark:bg-emerald-700" style={{ width: at(dti.greenMaxPercent) }} />
        <div
          className="absolute inset-y-0 bg-amber-300 dark:bg-amber-700"
          style={{ left: at(dti.greenMaxPercent), width: `calc(${at(dti.amberMaxPercent)} - ${at(dti.greenMaxPercent)})` }}
        />
        <div className="absolute inset-y-0 right-0 bg-red-300 dark:bg-red-800" style={{ left: at(dti.amberMaxPercent) }} />
        <div className="absolute inset-y-[-2px] w-1 -translate-x-1/2 rounded bg-foreground" style={{ left: at(dti.ratioPercent) }} />
      </div>
      <div className="flex justify-between font-mono text-xs text-muted-foreground">
        <span>0%</span>
        <span>
          green ≤ {percent(dti.greenMaxPercent, 0)} · amber ≤ {percent(dti.amberMaxPercent, 0)}
        </span>
        <span>{SCALE_MAX}%+</span>
      </div>
      {showBreakdown && (
        <dl className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-1 border-t pt-3 text-sm">
          <dt className="text-muted-foreground">Existing debt payments</dt>
          <dd className="text-right font-mono">{money(dti.existingMonthlyDebt)}</dd>
          <dt className="text-muted-foreground">Housing</dt>
          <dd className="text-right font-mono">{money(dti.housingPayment)}</dd>
          <dt className="text-muted-foreground">This loan, per month</dt>
          <dd className="text-right font-mono">{money(dti.monthlyInstallment)}</dd>
          <dt className="font-medium">Total monthly debt</dt>
          <dd className="text-right font-mono font-medium">{money(dti.totalMonthlyDebt)}</dd>
          <dt className="text-muted-foreground">÷ Gross monthly income</dt>
          <dd className="text-right font-mono">{money(dti.monthlyIncome)}</dd>
        </dl>
      )}
    </div>
  )
}
