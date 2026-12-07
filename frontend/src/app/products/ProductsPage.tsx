import { useState } from 'react'
import { Pencil, Plus, TriangleAlert } from 'lucide-react'
import type { Product } from '@/api/types'
import { useSession } from '@/auth/useSession'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { METHOD_LABELS } from '@/loans/labels'
import { products } from '@/loans/api'
import { frequencyWord, money, moneyWhole, percent } from '@/lib/format'
import { useLoad } from '@/lib/useLoad'
import { ProductForm } from './ProductForm'

export function ProductsPage() {
  const { user } = useSession()
  const list = useLoad(() => products.list(true), `${user?.id}`)
  const [editing, setEditing] = useState<Product | 'new' | null>(null)

  if (user?.role !== 'ADMIN') {
    return <Alert tone="info">Products are managed by admins. Switch to Admin in the demo banner to edit them.</Alert>
  }

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-4">
        <div className="space-y-1">
          <h1 className="text-3xl font-semibold">Loan products</h1>
          <p className="text-sm text-muted-foreground">Changes apply to new applications. Submitted ones keep the terms they were priced with.</p>
        </div>
        {editing === null && (
          <Button variant="brand" onClick={() => setEditing('new')}>
            <Plus aria-hidden="true" /> New product
          </Button>
        )}
      </header>

      {editing !== null && (
        <ProductForm
          product={editing === 'new' ? null : editing}
          onCancel={() => setEditing(null)}
          onSaved={() => {
            setEditing(null)
            list.reload()
          }}
        />
      )}

      {list.error ? (
        <LoadError error={list.error} onRetry={list.reload} />
      ) : !list.data ? (
        <LoadingBlock rows={3} label="Loading products" />
      ) : (
        <ul className="grid gap-4 md:grid-cols-2">
          {list.data.map((p) => (
            <li key={p.id}>
              <Card className="h-full space-y-3 p-5">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <h2 className="font-semibold">{p.name}</h2>
                    <p className="font-mono text-xs text-muted-foreground">{p.code}</p>
                  </div>
                  <div className="flex items-center gap-2">
                    {!p.active && <span className="rounded-full bg-muted px-2 py-0.5 text-xs">Inactive</span>}
                    <Button variant="ghost" size="sm" onClick={() => setEditing(p)} aria-label={`Edit ${p.name}`}>
                      <Pencil aria-hidden="true" /> Edit
                    </Button>
                  </div>
                </div>
                <p className="text-sm text-muted-foreground">{p.description}</p>
                <dl className="grid grid-cols-2 gap-x-4 gap-y-1 text-sm">
                  <dt className="text-muted-foreground">Amount</dt>
                  <dd className="font-mono">
                    {moneyWhole(p.minAmount)}–{moneyWhole(p.maxAmount)}
                  </dd>
                  <dt className="text-muted-foreground">Term</dt>
                  <dd>
                    {p.minTerm}–{p.maxTerm} {frequencyWord(p.frequency)}
                  </dd>
                  <dt className="text-muted-foreground">Rate</dt>
                  <dd>
                    {percent(p.annualRatePercent)} {METHOD_LABELS[p.interestMethod].toLowerCase()}
                  </dd>
                  <dt className="text-muted-foreground">Fee</dt>
                  <dd>{p.fee.value === 0 ? 'None' : p.fee.type === 'PERCENT' ? percent(p.fee.value) : money(p.fee.value)}</dd>
                  <dt className="text-muted-foreground">Late fee</dt>
                  <dd>
                    {percent(p.lateFeePercent)} after {p.graceDays} days
                  </dd>
                  <dt className="text-muted-foreground">Highest APR</dt>
                  <dd className="flex items-center gap-1 font-mono">
                    {percent(p.maxAprPercent)}
                    {p.aprWarning && <TriangleAlert className="size-4 text-warning-foreground" aria-label="Above the APR warning cap" />}
                  </dd>
                </dl>
              </Card>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
