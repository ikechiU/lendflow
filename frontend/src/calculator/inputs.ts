export type Method = 'REDUCING_BALANCE' | 'FLAT'

export interface CalculatorInputs {
  amount: string
  months: string
  rate: string
  method: Method
}

export const DEFAULTS: CalculatorInputs = { amount: '10000', months: '12', rate: '12', method: 'REDUCING_BALANCE' }

export const LIMITS = { amount: [100, 1_000_000], months: [1, 360], rate: [0, 100] } as const

export interface Valid {
  principal: number
  termCount: number
  annualRatePercent: number
}

export type Checked = { ok: true; value: Valid } | { ok: false; errors: Partial<Record<keyof Valid, string>> }

function number(text: string): number {
  const cleaned = text.replace(/[$,%\s]/g, '')
  return cleaned === '' ? Number.NaN : Number(cleaned)
}

/** Checks inputs against the same limits the API enforces, so a bad value never costs a request. */
export function check(inputs: CalculatorInputs): Checked {
  const principal = number(inputs.amount)
  const termCount = number(inputs.months)
  const annualRatePercent = number(inputs.rate)
  const errors: Partial<Record<keyof Valid, string>> = {}
  const [minA, maxA] = LIMITS.amount
  if (!(principal >= minA && principal <= maxA) || Math.round(principal * 100) !== principal * 100) {
    errors.principal = 'Enter $100 to $1,000,000'
  }
  const [minM, maxM] = LIMITS.months
  if (!Number.isInteger(termCount) || termCount < minM || termCount > maxM) {
    errors.termCount = 'Enter 1 to 360 months'
  }
  const [minR, maxR] = LIMITS.rate
  if (!(annualRatePercent >= minR && annualRatePercent <= maxR)) {
    errors.annualRatePercent = 'Enter 0% to 100%'
  }
  return Object.keys(errors).length ? { ok: false, errors } : { ok: true, value: { principal, termCount, annualRatePercent } }
}
