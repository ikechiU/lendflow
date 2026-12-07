import { useId, useState } from 'react'
import type { Product, ProductRequest } from '@/api/types'
import { ApiError } from '@/auth/session'
import { FormField } from '@/components/FormField'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Label } from '@/components/ui/label'
import { Select } from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import { products } from '@/loans/api'

type Values = Record<
  | 'code'
  | 'name'
  | 'description'
  | 'minAmount'
  | 'maxAmount'
  | 'minTerm'
  | 'maxTerm'
  | 'frequency'
  | 'interestMethod'
  | 'annualRatePercent'
  | 'feeType'
  | 'feeValue'
  | 'graceDays'
  | 'lateFeePercent',
  string
> & { active: boolean }

function initial(p: Product | null): Values {
  return {
    code: p?.code ?? '',
    name: p?.name ?? '',
    description: p?.description ?? '',
    minAmount: String(p?.minAmount ?? 1000),
    maxAmount: String(p?.maxAmount ?? 25000),
    minTerm: String(p?.minTerm ?? 6),
    maxTerm: String(p?.maxTerm ?? 36),
    frequency: p?.frequency ?? 'MONTHLY',
    interestMethod: p?.interestMethod ?? 'REDUCING_BALANCE',
    annualRatePercent: String(p?.annualRatePercent ?? 10),
    feeType: p?.fee.type ?? 'PERCENT',
    feeValue: String(p?.fee.value ?? 0),
    graceDays: String(p?.graceDays ?? 3),
    lateFeePercent: String(p?.lateFeePercent ?? 5),
    active: p?.active ?? true,
  }
}

const num = (text: string) => Number(text.replace(/[$,\s%]/g, ''))

/** Create or edit a product. The server checks the whole combination and prices its extremes. */
export function ProductForm({ product, onCancel, onSaved }: { product: Product | null; onCancel: () => void; onSaved: () => void }) {
  const [values, setValues] = useState<Values>(() => initial(product))
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const ids = { description: useId(), frequency: useId(), method: useId(), feeType: useId(), active: useId() }

  const set = (field: keyof Values) => (event: { target: { value: string } }) => {
    setValues((v) => ({ ...v, [field]: event.target.value }))
    setErrors((e) => ({ ...e, [field]: '' }))
  }

  async function save() {
    setSaving(true)
    setError(null)
    setErrors({})
    const body: ProductRequest = {
      code: values.code.trim(),
      name: values.name.trim(),
      description: values.description.trim(),
      minAmount: num(values.minAmount),
      maxAmount: num(values.maxAmount),
      minTerm: num(values.minTerm),
      maxTerm: num(values.maxTerm),
      frequency: values.frequency as ProductRequest['frequency'],
      interestMethod: values.interestMethod as ProductRequest['interestMethod'],
      annualRatePercent: num(values.annualRatePercent),
      fee: { type: values.feeType as 'PERCENT' | 'FLAT', value: num(values.feeValue) },
      graceDays: num(values.graceDays),
      lateFeePercent: num(values.lateFeePercent),
      active: values.active,
      version: product?.version,
    }
    try {
      if (product) await products.update(product.id, body)
      else await products.create(body)
      onSaved()
    } catch (e) {
      if (e instanceof ApiError) {
        setErrors(e.problem.errors ?? {})
        setError(e.message)
      } else {
        setError('Couldn’t save. Check your connection and try again.')
      }
    } finally {
      setSaving(false)
    }
  }

  return (
    <Card className="p-5">
      <form
        noValidate
        className="space-y-5"
        onSubmit={(event) => {
          event.preventDefault()
          void save()
        }}
      >
        <h2 className="text-lg font-semibold">{product ? `Edit ${product.name}` : 'New product'}</h2>
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField label="Name" value={values.name} onChange={set('name')} error={errors.name} />
          <FormField
            label="Code"
            value={values.code}
            onChange={set('code')}
            error={errors.code}
            disabled={product != null}
            hint={product ? 'Fixed once created' : 'Capital letters, digits and underscores'}
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor={ids.description}>Description</Label>
          <Textarea id={ids.description} rows={2} maxLength={300} value={values.description} onChange={set('description')} />
        </div>
        <div className="grid gap-4 sm:grid-cols-4">
          <FormField label="Min amount ($)" inputMode="decimal" value={values.minAmount} onChange={set('minAmount')} error={errors.minAmount} />
          <FormField label="Max amount ($)" inputMode="decimal" value={values.maxAmount} onChange={set('maxAmount')} error={errors.maxAmount} />
          <FormField label="Min term" inputMode="numeric" value={values.minTerm} onChange={set('minTerm')} error={errors.minTerm} />
          <FormField label="Max term" inputMode="numeric" value={values.maxTerm} onChange={set('maxTerm')} error={errors.maxTerm} />
        </div>
        <div className="grid gap-4 sm:grid-cols-3">
          <div className="space-y-1.5">
            <Label htmlFor={ids.frequency}>Payments</Label>
            <Select id={ids.frequency} value={values.frequency} onChange={set('frequency')}>
              <option value="MONTHLY">Monthly</option>
              <option value="WEEKLY">Weekly</option>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor={ids.method}>Interest method</Label>
            <Select id={ids.method} value={values.interestMethod} onChange={set('interestMethod')}>
              <option value="REDUCING_BALANCE">Reducing balance</option>
              <option value="FLAT">Flat rate</option>
            </Select>
          </div>
          <FormField label="Annual rate (%)" inputMode="decimal" value={values.annualRatePercent} onChange={set('annualRatePercent')} error={errors.annualRatePercent} />
        </div>
        <div className="grid gap-4 sm:grid-cols-4">
          <div className="space-y-1.5">
            <Label htmlFor={ids.feeType}>Origination fee</Label>
            <Select id={ids.feeType} value={values.feeType} onChange={set('feeType')}>
              <option value="PERCENT">Percent of amount</option>
              <option value="FLAT">Flat amount</option>
            </Select>
          </div>
          <FormField
            label={values.feeType === 'PERCENT' ? 'Fee (%)' : 'Fee ($)'}
            inputMode="decimal"
            value={values.feeValue}
            onChange={set('feeValue')}
            error={errors['fee.value']}
          />
          <FormField label="Grace days" inputMode="numeric" value={values.graceDays} onChange={set('graceDays')} error={errors.graceDays} />
          <FormField label="Late fee (%)" inputMode="decimal" value={values.lateFeePercent} onChange={set('lateFeePercent')} error={errors.lateFeePercent} />
        </div>
        <label htmlFor={ids.active} className="flex items-center gap-2 text-sm">
          <input
            id={ids.active}
            type="checkbox"
            className="size-4 accent-[var(--brand)]"
            checked={values.active}
            onChange={(e) => setValues((v) => ({ ...v, active: e.target.checked }))}
          />
          Offered to borrowers
        </label>
        {error && <Alert tone="error">{error}</Alert>}
        <div className="flex justify-end gap-2">
          <Button type="button" variant="ghost" onClick={onCancel}>
            Cancel
          </Button>
          <Button type="submit" variant="brand" disabled={saving}>
            {product ? 'Save changes' : 'Create product'}
          </Button>
        </div>
      </form>
    </Card>
  )
}
