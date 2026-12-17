import type { Frequency, InterestMethod, Quote } from '@/api/types'
import { add, decimal, divide, fromCents, multiply, negate, ONE, powNegative, subtract, toNumber, toUnits, ZERO, type Decimal } from './decimal'

/**
 * The backend's loan engine (domain/finance) in TypeScript, so the public calculator answers without
 * a request. Both run shared/finance/golden-vectors.json in their tests, so they can't drift apart.
 * Applications are still priced by the server.
 */
export interface Terms {
  /** Dollars, at most 2 decimals. */
  principal: string
  /** Nominal annual rate in percent: "12.5". */
  annualRatePercent: string
  termCount: number
  frequency: Frequency
  method: InterestMethod
  /** Percent of principal ("2.5") or dollars ("50.00"), deducted when the loan is paid out. */
  fee?: { type: 'PERCENT' | 'FLAT'; value: string }
  /** ISO date the money is paid out. */
  disbursementDate: string
}

/** The terms can't make a schedule: rounded to cents, the payments don't repay the loan on time. */
export class TooSmallError extends Error {
  constructor() {
    super('This amount is too small for that many payments at this rate.')
  }
}

/** app.finance.apr-warning-cap on the server; a test checks that they agree. */
export const APR_CAP_PERCENT = 35

const PERIODS_PER_YEAR: Record<Frequency, number> = { MONTHLY: 12, WEEKLY: 52 }
const HUNDRED = decimal(100)

const toCents = (value: Decimal) => toUnits(value, 2)
const dollars = (cents: bigint) => Number(cents) / 100

/** One installment, in cents. */
interface Line {
  principal: bigint
  interest: bigint
  balance: bigint
}

export function quote(terms: Terms): Quote {
  const principal = toCents(decimal(terms.principal))
  const annualRate = divide(decimal(terms.annualRatePercent), HUNDRED)
  const periods = decimal(PERIODS_PER_YEAR[terms.frequency])
  const n = terms.termCount

  const lines =
    terms.method === 'FLAT' ? flat(principal, annualRate, periods, n) : reducingBalance(principal, divide(annualRate, periods), n)
  const amounts = lines.map((l) => l.principal + l.interest)
  const totalInterest = lines.reduce((sum, l) => sum + l.interest, 0n)
  const fee = feeCents(terms.fee, principal)
  const net = principal - fee
  const periodicApr = periodicRate(net, amounts)
  const apr = toUnits(multiply(periodicApr, periods), 6)

  return {
    currency: 'USD',
    principal: dollars(principal),
    installmentAmount: dollars(amounts[0]),
    totalInterest: dollars(totalInterest),
    fee: dollars(fee),
    netDisbursed: dollars(net),
    totalCostOfBorrowing: dollars(totalInterest + fee),
    totalOfPayments: dollars(principal + totalInterest),
    aprPercent: Number(apr) / 10_000,
    aprCapPercent: APR_CAP_PERCENT,
    aprExceedsCap: apr > BigInt(APR_CAP_PERCENT) * 10_000n,
    disbursementDate: terms.disbursementDate,
    installments: lines.map((l, i) => ({
      number: i + 1,
      dueDate: dueDate(terms.disbursementDate, terms.frequency, i + 1),
      principal: dollars(l.principal),
      interest: dollars(l.interest),
      amount: dollars(amounts[i]),
      balanceAfter: dollars(l.balance),
    })),
  }
}

/** Interest on the original principal, spread evenly; the last installment takes the rounding remainder. */
function flat(principal: bigint, annualRate: Decimal, periods: Decimal, n: number): Line[] {
  const count = decimal(n)
  const earlier = BigInt(n - 1)
  const totalInterest = toCents(divide(multiply(multiply(fromCents(principal), annualRate), count), periods))
  const p = toCents(divide(fromCents(principal), count))
  const i = toCents(divide(fromCents(totalInterest), count))
  if ((n > 1 && p === 0n) || p * earlier > principal || i * earlier > totalInterest) throw new TooSmallError()
  return Array.from({ length: n }, (_, k) =>
    k === n - 1
      ? { principal: principal - p * earlier, interest: totalInterest - i * earlier, balance: 0n }
      : { principal: p, interest: i, balance: principal - p * BigInt(k + 1) },
  )
}

/** Equal installments with interest on what is still owed; the last one repays whatever is left. */
function reducingBalance(principal: bigint, rate: Decimal, n: number): Line[] {
  const payment = levelPayment(principal, rate, n)
  const lines: Line[] = []
  let balance = principal
  for (let k = 1; k <= n; k++) {
    const interest = toCents(multiply(fromCents(balance), rate))
    const p = k === n ? balance : payment - interest
    if (k < n && (p <= 0n || p >= balance)) throw new TooSmallError()
    balance -= p
    lines.push({ principal: p, interest, balance })
  }
  return lines
}

/** P × r ÷ (1 − (1 + r)^−n), in cents; P ÷ n without interest. */
function levelPayment(principal: bigint, rate: Decimal, n: number): bigint {
  if (rate.digits === 0n) return toCents(divide(fromCents(principal), decimal(n)))
  const discount = powNegative(add(ONE, rate), n)
  return toCents(divide(multiply(fromCents(principal), rate), subtract(ONE, discount)))
}

function feeCents(fee: Terms['fee'], principal: bigint): bigint {
  if (!fee) return 0n
  const value = decimal(fee.value)
  const cents = fee.type === 'FLAT' ? toCents(value) : toCents(multiply(fromCents(principal), divide(value, HUNDRED)))
  if (cents >= principal) throw new Error('The fee must be less than the amount borrowed.')
  return cents
}

/**
 * The rate per period at which the installments are worth exactly what was paid out today.
 * Newton's method, started from an ordinary floating-point answer so that only a step or two of the
 * slower decimal arithmetic is left.
 */
function periodicRate(net: bigint, amounts: bigint[]): Decimal {
  if (amounts.reduce((a, b) => a + b, 0n) === net) return ZERO
  const target = fromCents(net)
  let rate = decimal(approximateRate(Number(net), amounts.map(Number)).toFixed(20))
  for (let step = 0; step < 60; step++) {
    const v = divide(ONE, add(ONE, rate))
    let vk = ONE
    let value = negate(target)
    let slope = ZERO
    amounts.forEach((cents, k) => {
      vk = multiply(vk, v)
      const term = multiply(fromCents(cents), vk)
      value = add(value, term, 34)
      slope = subtract(slope, multiply(multiply(term, v), decimal(k + 1)), 34)
    })
    const change = divide(value, slope)
    rate = subtract(rate, change, 34)
    if (Math.abs(toNumber(change)) <= 1e-24) return rate
  }
  throw new Error('The APR did not converge.')
}

/** From 0, Newton climbs to the answer without overshooting: the curve falls and flattens out. */
function approximateRate(net: number, amounts: number[]): number {
  let rate = 0
  for (let step = 0; step < 100; step++) {
    const v = 1 / (1 + rate)
    let vk = 1
    let value = -net
    let slope = 0
    amounts.forEach((a, k) => {
      vk *= v
      value += a * vk
      slope -= (k + 1) * a * vk * v
    })
    const next = Math.max(0, rate - value / slope)
    if (Math.abs(next - rate) < 1e-15) return next
    rate = next
  }
  return rate
}

/** Always counted from the payout date, so Jan 31 gives Feb 28 and then Mar 31. */
function dueDate(disbursed: string, frequency: Frequency, number: number): string {
  const [year, month, dayOfMonth] = disbursed.split('-').map(Number)
  if (frequency === 'WEEKLY') return iso(new Date(Date.UTC(year, month - 1, dayOfMonth + 7 * number)))
  const lastDay = new Date(Date.UTC(year, month + number, 0)).getUTCDate()
  return iso(new Date(Date.UTC(year, month - 1 + number, Math.min(dayOfMonth, lastDay))))
}

const iso = (date: Date) => date.toISOString().slice(0, 10)
