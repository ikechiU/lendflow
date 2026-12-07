import { TriangleAlert } from 'lucide-react'
import type { InterestMethod, Quote } from '@/api/types'
import { money, percent } from '@/lib/format'

/** Cost-of-borrowing disclosure: the four boxes lenders must show, plus the APR cap warning. */
export function Disclosure({ quote, method }: { quote: Quote; method: InterestMethod }) {
  const boxes = [
    { label: 'APR', value: percent(quote.aprPercent, 2), hint: 'The yearly cost, fees included' },
    { label: 'Finance charge', value: money(quote.totalCostOfBorrowing), hint: 'Interest plus fees' },
    { label: 'Amount financed', value: money(quote.netDisbursed), hint: `${money(quote.principal)} less ${money(quote.fee)} fee` },
    { label: 'Total of payments', value: money(quote.totalOfPayments), hint: `${quote.installments.length} payments` },
  ]
  return (
    <div className="space-y-3">
      <dl className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        {boxes.map((box) => (
          <div key={box.label} className="rounded-lg border bg-background p-3">
            <dt className="text-xs font-medium tracking-wide text-muted-foreground uppercase">{box.label}</dt>
            <dd className="mt-1 font-mono text-lg font-semibold">{box.value}</dd>
            <dd className="text-xs text-muted-foreground">{box.hint}</dd>
          </div>
        ))}
      </dl>
      {method === 'FLAT' && (
        <p className="text-sm text-muted-foreground">
          This is a flat-rate loan: interest is charged on the full amount for the whole term, even as you repay it.
          That is why the APR is well above the nominal rate.
        </p>
      )}
      {quote.aprExceedsCap && (
        <p className="flex items-start gap-2 rounded-md border border-warning-foreground/20 bg-warning-bg px-3 py-2 text-sm text-warning-foreground">
          <TriangleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          APR is above the {percent(quote.aprCapPercent, 0)} warning cap.
        </p>
      )}
    </div>
  )
}
