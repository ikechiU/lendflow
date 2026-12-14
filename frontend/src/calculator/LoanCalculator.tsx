import { useId, useState } from 'react'
import { Link } from 'react-router'
import { ArrowRight } from 'lucide-react'
import { buttonVariants } from '@/components/ui/button-variants'
import { Card } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { day, money, percent } from '@/lib/format'
import { cn } from '@/lib/utils'
import { check, DEFAULTS, type CalculatorInputs, type Method } from './inputs'
import { useQuotes } from './useQuotes'

const METHODS: { value: Method; label: string; hint: string }[] = [
  { value: 'REDUCING_BALANCE', label: 'Reducing balance', hint: 'Interest on what you still owe' },
  { value: 'FLAT', label: 'Flat', hint: 'Interest on the full amount, every month' },
]

/** Public loan calculator: priced by the same API that prices real applications. */
export function LoanCalculator() {
  const [inputs, setInputs] = useState<CalculatorInputs>(DEFAULTS)
  const checked = check(inputs)
  const { quotes, loading, error } = useQuotes(checked.ok ? checked.value : null, inputs.method)
  const errors = checked.ok ? {} : checked.errors
  const set = (field: keyof CalculatorInputs) => (value: string) => setInputs((i) => ({ ...i, [field]: value }))
  const stale = !checked.ok || loading
  const q = quotes?.chosen
  const other = quotes?.other
  const extra = q && other ? other.totalInterest - q.totalInterest : 0

  return (
    <Card className="grid gap-8 p-6 sm:p-8 lg:grid-cols-[1fr_1.1fr]">
      <form className="space-y-6" onSubmit={(e) => e.preventDefault()} aria-label="Loan details">
        <Field
          label="Amount"
          prefix="$"
          value={inputs.amount}
          onChange={set('amount')}
          error={errors.principal}
          slider={{ min: 500, max: 50000, step: 500 }}
          inputMode="decimal"
        />
        <Field
          label="Term in months"
          value={inputs.months}
          onChange={set('months')}
          error={errors.termCount}
          slider={{ min: 3, max: 60, step: 1 }}
          inputMode="numeric"
        />
        <Field
          label="Annual interest rate"
          suffix="%"
          value={inputs.rate}
          onChange={set('rate')}
          error={errors.annualRatePercent}
          slider={{ min: 0, max: 36, step: 0.5 }}
          inputMode="decimal"
        />
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Interest method</legend>
          <div className="grid gap-2 sm:grid-cols-2">
            {METHODS.map((m) => (
              <label
                key={m.value}
                className={cn(
                  'cursor-pointer rounded-md border p-3 text-sm has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-brand',
                  inputs.method === m.value ? 'border-brand bg-brand/5' : 'hover:bg-muted',
                )}
              >
                <input
                  type="radio"
                  name="method"
                  value={m.value}
                  checked={inputs.method === m.value}
                  onChange={() => setInputs((i) => ({ ...i, method: m.value }))}
                  className="sr-only"
                />
                <span className="block font-medium">{m.label}</span>
                <span className="block text-muted-foreground">{m.hint}</span>
              </label>
            ))}
          </div>
        </fieldset>
      </form>

      <section aria-label="Your quote" aria-live="polite" aria-busy={stale} className="flex flex-col gap-5">
        {error ? (
          <p role="alert" className="rounded-md bg-warning-bg p-4 text-sm text-warning-foreground">
            {error}
          </p>
        ) : !q ? (
          <p className="text-muted-foreground">{checked.ok ? 'Pricing your loan…' : 'Fix the highlighted fields to see a quote.'}</p>
        ) : (
          <div className={cn('flex flex-col gap-5 transition-opacity', stale && 'opacity-50')}>
            <div>
              <p className="text-sm text-muted-foreground">Monthly payment</p>
              <p className="font-mono text-4xl font-semibold">{money(q.installmentAmount)}</p>
              <p className="text-sm text-muted-foreground">
                {q.installments.length} payments, first due {day(q.installments[0]?.dueDate)}
              </p>
            </div>
            <dl className="grid grid-cols-2 gap-x-6 gap-y-3 text-sm">
              <Row term="APR" value={percent(q.aprPercent)} />
              <Row term="Total interest" value={money(q.totalInterest)} />
              <Row term="You receive" value={money(q.netDisbursed)} />
              <Row term="Total repaid" value={money(q.totalOfPayments)} />
            </dl>
            {other && Math.abs(extra) >= 0.01 && (
              <p className="rounded-md bg-muted p-3 text-sm">
                {inputs.method === 'REDUCING_BALANCE' ? (
                  <>
                    The same rate charged <strong>flat</strong> would cost <strong>{money(extra)}</strong> more in
                    interest, an APR of {percent(other.aprPercent)}.
                  </>
                ) : (
                  <>
                    Charged on a <strong>reducing balance</strong>, the same rate would cost{' '}
                    <strong>{money(-extra)}</strong> less in interest. Flat's real cost is an APR of{' '}
                    {percent(q.aprPercent)}, not {percent(Number(inputs.rate))}.
                  </>
                )}
              </p>
            )}
            {q.aprExceedsCap && (
              <p className="text-sm text-warning-foreground">
                This APR is above the {percent(q.aprCapPercent)} cap many U.S. states use for consumer loans.
              </p>
            )}
            <details className="text-sm">
              <summary className="cursor-pointer text-muted-foreground">See the full schedule</summary>
              <div className="mt-2 max-h-72 overflow-auto">
                <table className="w-full">
                  <thead className="sticky top-0 bg-card">
                    <tr className="border-b text-left text-xs text-muted-foreground">
                      <th scope="col" className="py-1.5 font-medium">#</th>
                      <th scope="col" className="py-1.5 font-medium">Due</th>
                      <th scope="col" className="py-1.5 text-right font-medium">Principal</th>
                      <th scope="col" className="py-1.5 text-right font-medium">Interest</th>
                      <th scope="col" className="py-1.5 text-right font-medium">Balance</th>
                    </tr>
                  </thead>
                  <tbody className="font-mono">
                    {q.installments.map((r) => (
                      <tr key={r.number} className="border-b last:border-0">
                        <td className="py-1.5">{r.number}</td>
                        <td className="py-1.5 font-sans">{day(r.dueDate)}</td>
                        <td className="py-1.5 text-right">{money(r.principal)}</td>
                        <td className="py-1.5 text-right">{money(r.interest)}</td>
                        <td className="py-1.5 text-right">{money(r.balanceAfter)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </details>
          </div>
        )}
        <div className="mt-auto space-y-2 pt-2">
          <Link to="/login" className={buttonVariants({ size: 'lg' })}>
            Apply in the demo
            <ArrowRight aria-hidden="true" />
          </Link>
          <p className="text-xs text-muted-foreground">
            Example pricing for a loan paid out today, with no fees. In the demo, products set their own rates and
            fees.
          </p>
        </div>
      </section>
    </Card>
  )
}

function Row({ term, value }: { term: string; value: string }) {
  return (
    <div>
      <dt className="text-muted-foreground">{term}</dt>
      <dd className="font-mono text-base font-medium">{value}</dd>
    </div>
  )
}

interface FieldProps {
  label: string
  value: string
  onChange: (value: string) => void
  error?: string
  prefix?: string
  suffix?: string
  slider: { min: number; max: number; step: number }
  inputMode: 'decimal' | 'numeric'
}

function Field({ label, value, onChange, error, prefix, suffix, slider, inputMode }: FieldProps) {
  const id = useId()
  const numeric = Number(value.replace(/[$,%\s]/g, ''))
  const position = Number.isFinite(numeric) ? Math.min(slider.max, Math.max(slider.min, numeric)) : slider.min
  return (
    <div className="space-y-2">
      <Label htmlFor={id}>{label}</Label>
      <div className="relative">
        {prefix && <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-muted-foreground">{prefix}</span>}
        <Input
          id={id}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          inputMode={inputMode}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? `${id}-error` : undefined}
          className={cn('font-mono', prefix && 'pl-7', suffix && 'pr-8')}
        />
        {suffix && <span className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground">{suffix}</span>}
      </div>
      <input
        type="range"
        min={slider.min}
        max={slider.max}
        step={slider.step}
        value={position}
        onChange={(e) => onChange(e.target.value)}
        aria-label={`${label} slider`}
        className="w-full accent-[var(--brand)]"
      />
      {error && (
        <p id={`${id}-error`} className="text-sm text-destructive">
          {error}
        </p>
      )}
    </div>
  )
}
