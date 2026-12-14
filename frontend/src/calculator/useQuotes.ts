import { useEffect, useState } from 'react'
import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type { Quote } from '@/api/types'
import { ApiError } from '@/auth/session'
import type { Method, Valid } from './inputs'

export interface Quotes {
  chosen: Quote
  /** The same loan priced with the other method, for the comparison line. */
  other: Quote
}

type State = { quotes: Quotes | null; loading: boolean; error: string | null }

const DELAY_MS = 350

function price(value: Valid, method: Method) {
  return unwrap<Quote>(
    api.POST('/api/v1/schedule/preview', { body: { ...value, frequency: 'MONTHLY', method } }),
  )
}

/** Prices both methods once typing pauses; a slower, older answer never replaces a newer one. */
export function useQuotes(value: Valid | null, method: Method): State {
  const [state, setState] = useState<State>({ quotes: null, loading: true, error: null })
  const key = value ? `${value.principal}|${value.termCount}|${value.annualRatePercent}|${method}` : null

  useEffect(() => {
    if (!value) return
    let live = true
    const timer = setTimeout(() => {
      setState((s) => ({ ...s, loading: true }))
      const other: Method = method === 'FLAT' ? 'REDUCING_BALANCE' : 'FLAT'
      Promise.all([price(value, method), price(value, other)])
        .then(([chosen, alt]) => live && setState({ quotes: { chosen, other: alt }, loading: false, error: null }))
        .catch((e: unknown) => {
          if (!live) return
          const message =
            e instanceof ApiError && e.status === 429
              ? 'Too many quotes in a minute. Wait a moment and try again.'
              : 'Could not price this loan. Check the numbers and try again.'
          setState((s) => ({ ...s, loading: false, error: message }))
        })
    }, DELAY_MS)
    return () => {
      live = false
      clearTimeout(timer)
    }
    // key captures every field of value and method
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key])

  return state
}
