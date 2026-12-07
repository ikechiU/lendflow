import type { ApplicationDetail, DraftRequest, EmploymentStatus, Product } from '@/api/types'
import { moneyWhole } from '@/lib/format'

/** The wizard's form values. Numbers are kept as the strings typed, so partial input survives. */
export type DraftValues = {
  productId: number | null
  amount: string
  termCount: string
  purpose: string
  employmentStatus: EmploymentStatus | ''
  monthlyIncome: string
  monthlyDebtPayments: string
  housingPayment: string
}

export type DraftField = Exclude<keyof DraftValues, 'productId'> | 'productId'

export const EMPTY_DRAFT: DraftValues = {
  productId: null,
  amount: '',
  termCount: '',
  purpose: '',
  employmentStatus: '',
  monthlyIncome: '',
  monthlyDebtPayments: '',
  housingPayment: '',
}

export const STEPS = [
  { title: 'Product', fields: ['productId'] },
  { title: 'Amount and term', fields: ['amount', 'termCount'] },
  { title: 'Income and debts', fields: ['employmentStatus', 'monthlyIncome', 'monthlyDebtPayments', 'housingPayment', 'purpose'] },
  { title: 'Review', fields: [] },
] as const satisfies readonly { title: string; fields: readonly DraftField[] }[]

/** "12,500.50" → 12500.5; blank or unreadable → null. */
export function parseAmount(text: string): number | null {
  const cleaned = text.replace(/[$,\s]/g, '')
  if (cleaned === '') return null
  const value = Number(cleaned)
  return Number.isFinite(value) ? value : null
}

function hasCents(value: number) {
  return Math.round(value * 100) !== value * 100
}

/** Values in API shape. Unreadable numbers are left out (the step check reports them). */
export function toRequest(values: DraftValues): DraftRequest | null {
  if (values.productId == null) return null
  const amount = parseAmount(values.amount)
  const term = parseAmount(values.termCount)
  const money = (text: string) => {
    const value = parseAmount(text)
    return value != null && value >= 0 && !hasCents(value) ? value : undefined
  }
  return {
    productId: values.productId,
    amount: amount != null && amount > 0 && !hasCents(amount) ? amount : undefined,
    termCount: term != null && Number.isInteger(term) && term >= 1 && term <= 520 ? term : undefined,
    purpose: values.purpose.trim() || undefined,
    employmentStatus: values.employmentStatus || undefined,
    monthlyIncome: money(values.monthlyIncome),
    monthlyDebtPayments: money(values.monthlyDebtPayments),
    housingPayment: money(values.housingPayment),
  }
}

export function fromDetail(detail: ApplicationDetail): DraftValues {
  const text = (value: number | null) => (value == null ? '' : String(value))
  return {
    productId: detail.product.id,
    amount: text(detail.amount),
    termCount: text(detail.termCount),
    purpose: detail.purpose ?? '',
    employmentStatus: detail.employmentStatus ?? '',
    monthlyIncome: text(detail.monthlyIncome),
    monthlyDebtPayments: text(detail.monthlyDebtPayments),
    housingPayment: text(detail.housingPayment),
  }
}

/** Field errors for one step, checked in the browser before moving on. */
export function stepErrors(step: number, values: DraftValues, product: Product | undefined): Partial<Record<DraftField, string>> {
  const errors: Partial<Record<DraftField, string>> = {}
  if (step === 0 && values.productId == null) {
    errors.productId = 'Choose a product.'
  }
  if (step === 1 && product) {
    const amount = parseAmount(values.amount)
    if (amount == null) errors.amount = 'Enter an amount.'
    else if (hasCents(amount)) errors.amount = 'Use whole cents.'
    else if (amount < product.minAmount || amount > product.maxAmount)
      errors.amount = `Between ${moneyWhole(product.minAmount)} and ${moneyWhole(product.maxAmount)}.`
    const term = parseAmount(values.termCount)
    if (term == null) errors.termCount = 'Enter a term.'
    else if (!Number.isInteger(term) || term < product.minTerm || term > product.maxTerm)
      errors.termCount = `A whole number from ${product.minTerm} to ${product.maxTerm}.`
  }
  if (step === 2) {
    if (!values.employmentStatus) errors.employmentStatus = 'Choose one.'
    const income = parseAmount(values.monthlyIncome)
    if (income == null) errors.monthlyIncome = 'Enter your gross monthly income.'
    else if (income <= 0 || hasCents(income)) errors.monthlyIncome = 'Enter an amount above $0.'
    for (const field of ['monthlyDebtPayments', 'housingPayment'] as const) {
      const value = parseAmount(values[field])
      if (value == null) errors[field] = 'Enter an amount, or 0 if none.'
      else if (value < 0 || hasCents(value)) errors[field] = 'Enter $0 or more, in whole cents.'
    }
    if (values.purpose.length > 200) errors.purpose = 'Keep it under 200 characters.'
  }
  return errors
}

/** The step holding a field, so a server error can send the borrower back to it. */
export function stepOf(field: string): number {
  const index = STEPS.findIndex((step) => (step.fields as readonly string[]).includes(field))
  return index === -1 ? 0 : index
}
