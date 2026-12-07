import { useState } from 'react'
import type { Quote } from '@/api/types'
import { Button } from '@/components/ui/button'
import { day, money } from '@/lib/format'

const PREVIEW_ROWS = 6

/** The repayment schedule. Long schedules show the first rows until expanded; cards on mobile. */
export function ScheduleTable({ quote }: { quote: Quote }) {
  const [expanded, setExpanded] = useState(false)
  const rows = expanded ? quote.installments : quote.installments.slice(0, PREVIEW_ROWS)
  const hidden = quote.installments.length - rows.length
  return (
    <div className="space-y-3">
      <table className="hidden w-full text-sm sm:table">
        <caption className="sr-only">Repayment schedule</caption>
        <thead>
          <tr className="border-b text-left text-xs text-muted-foreground">
            <th scope="col" className="py-2 font-medium">#</th>
            <th scope="col" className="py-2 font-medium">Due</th>
            <th scope="col" className="py-2 text-right font-medium">Principal</th>
            <th scope="col" className="py-2 text-right font-medium">Interest</th>
            <th scope="col" className="py-2 text-right font-medium">Payment</th>
            <th scope="col" className="py-2 text-right font-medium">Balance after</th>
          </tr>
        </thead>
        <tbody className="font-mono">
          {rows.map((row) => (
            <tr key={row.number} className="border-b last:border-0">
              <td className="py-1.5 text-muted-foreground">{row.number}</td>
              <td className="py-1.5 font-sans">{day(row.dueDate)}</td>
              <td className="py-1.5 text-right">{money(row.principal)}</td>
              <td className="py-1.5 text-right">{money(row.interest)}</td>
              <td className="py-1.5 text-right font-medium">{money(row.amount)}</td>
              <td className="py-1.5 text-right">{money(row.balanceAfter)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <ol className="space-y-2 sm:hidden" aria-label="Repayment schedule">
        {rows.map((row) => (
          <li key={row.number} className="rounded-lg border bg-background p-3 text-sm">
            <div className="flex justify-between">
              <span className="font-medium">
                #{row.number} · {day(row.dueDate)}
              </span>
              <span className="font-mono font-medium">{money(row.amount)}</span>
            </div>
            <p className="mt-1 font-mono text-xs text-muted-foreground">
              {money(row.principal)} principal · {money(row.interest)} interest · {money(row.balanceAfter)} left
            </p>
          </li>
        ))}
      </ol>
      {quote.installments.length > PREVIEW_ROWS && (
        <Button variant="outline" size="sm" onClick={() => setExpanded((e) => !e)} aria-expanded={expanded}>
          {expanded ? 'Show fewer' : `Show all ${quote.installments.length} payments (${hidden} more)`}
        </Button>
      )}
      <p className="text-xs text-muted-foreground">
        Dates assume the loan is paid out on {day(quote.disbursementDate)}. Due dates do not move for weekends or holidays.
      </p>
    </div>
  )
}
