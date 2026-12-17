export type Method = 'REDUCING_BALANCE' | 'FLAT'

export interface CalculatorInputs {
  amount: string
  months: string
  rate: string
  method: Method
}

export const DEFAULTS: CalculatorInputs = { amount: '10000', months: '12', rate: '12', method: 'REDUCING_BALANCE' }

export const LIMITS = { amount: [100, 1_000_000], months: [1, 360], rate: [0, 100] } as const

/** Checked inputs. The decimals stay text, so the engine gets exactly what was typed. */
export interface Valid {
  principal: string
  termCount: number
  annualRatePercent: string
}

export type Checked = { ok: true; value: Valid } | { ok: false; errors: Partial<Record<keyof Valid, string>> }

/** The typed number as plain decimal text, or null if it isn't one, or is out of range or too precise. */
function plain(text: string, [min, max]: readonly [number, number], decimals: number): string | null {
  const match = /^(\d*)\.?(\d*)$/.exec(text.replace(/[$,%\s]/g, ''))
  if (!match || (!match[1] && !match[2])) return null
  const fraction = match[2].replace(/0+$/, '')
  const value = (match[1] || '0') + (fraction && `.${fraction}`)
  return fraction.length <= decimals && Number(value) >= min && Number(value) <= max ? value : null
}

/** Checks inputs against the same limits the API enforces. */
export function check(inputs: CalculatorInputs): Checked {
  const principal = plain(inputs.amount, LIMITS.amount, 2)
  const months = plain(inputs.months, LIMITS.months, 0)
  const annualRatePercent = plain(inputs.rate, LIMITS.rate, 4)
  if (principal !== null && months !== null && annualRatePercent !== null) {
    return { ok: true, value: { principal, termCount: Number(months), annualRatePercent } }
  }
  return {
    ok: false,
    errors: {
      ...(principal === null && { principal: 'Enter $100 to $1,000,000' }),
      ...(months === null && { termCount: 'Enter 1 to 360 months' }),
      ...(annualRatePercent === null && { annualRatePercent: 'Enter 0% to 100%' }),
    },
  }
}
