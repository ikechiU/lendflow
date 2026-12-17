import type { Quote } from '@/api/types'
import { quote, TooSmallError } from '@/finance/quote'
import type { Method, Valid } from './inputs'

export interface Quotes {
  chosen: Quote
  /** The same loan priced with the other method, for the comparison line; null if it can't be. */
  other: Quote | null
}

/** Prices a loan paid out on `today`, in the browser. Null when it is too small for its term. */
export function price(value: Valid, method: Method, today: string): Quotes | null {
  const priced = (m: Method) => {
    try {
      return quote({ ...value, method: m, frequency: 'MONTHLY', disbursementDate: today })
    } catch (e) {
      if (e instanceof TooSmallError) return null
      throw e
    }
  }
  const chosen = priced(method)
  return chosen && { chosen, other: priced(method === 'FLAT' ? 'REDUCING_BALANCE' : 'FLAT') }
}
