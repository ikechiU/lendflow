import * as fc from 'fast-check'
import { decimal, divide, multiply, toUnits, type Decimal } from './decimal'
import { quote, TooSmallError, type Terms } from './quote'

/** Rules that hold for every loan, tried on random ones. A failure prints the smallest loan that breaks one. */

const fixed = (max: number, decimals: number, min = 0) =>
  fc.integer({ min: min * 10 ** decimals, max: max * 10 ** decimals }).map((n) => (n / 10 ** decimals).toFixed(decimals))

const terms: fc.Arbitrary<Terms> = fc.constantFrom('MONTHLY' as const, 'WEEKLY' as const).chain((frequency) =>
  fc.record({
    principal: fixed(1_000_000, 2, 100),
    annualRatePercent: fixed(100, 4),
    termCount: fc.integer({ min: 1, max: frequency === 'MONTHLY' ? 360 : 520 }),
    frequency: fc.constant(frequency),
    method: fc.constantFrom('FLAT' as const, 'REDUCING_BALANCE' as const),
    fee: fc.option(fc.record({ type: fc.constant('PERCENT' as const), value: fixed(10, 2) }), { nil: undefined }),
    disbursementDate: fc.integer({ min: 0, max: 1500 }).map((d) => new Date(Date.UTC(2026, 0, 1 + d)).toISOString().slice(0, 10)),
  }),
)

const cents = (dollars: number) => Math.round(dollars * 100)

test('a schedule repays exactly what was borrowed', () => {
  let refused = 0
  fc.assert(
    fc.property(terms, (t) => {
      let q
      try {
        q = quote(t)
      } catch (e) {
        expect(e).toBeInstanceOf(TooSmallError)
        refused++
        return
      }
      expect(q.installments).toHaveLength(t.termCount)
      let balance = cents(Number(t.principal))
      let due = t.disbursementDate
      for (const row of q.installments) {
        expect(cents(row.amount)).toBe(cents(row.principal) + cents(row.interest))
        balance -= cents(row.principal)
        expect(cents(row.balanceAfter)).toBe(balance)
        expect(Math.min(row.principal, row.interest, row.balanceAfter)).toBeGreaterThanOrEqual(0)
        expect(row.dueDate > due).toBe(true)
        due = row.dueDate
      }
      expect(balance).toBe(0)
      expect(cents(q.totalOfPayments)).toBe(cents(q.principal) + cents(q.totalInterest))
      expect(cents(q.netDisbursed) + cents(q.fee)).toBe(cents(q.principal))
    }),
    { numRuns: 500 },
  )
  expect(refused).toBeLessThan(250)
})

test('products and quotients keep 34 digits, to the nearest, ties to even', () => {
  const value = fc
    .record({ digits: fc.bigInt({ min: 1n, max: 10n ** 34n - 1n }), exponent: fc.integer({ min: -40, max: 0 }) })
    .map((d): Decimal => d)
  /** |got − n/d| is at most half a unit in got's last place; on an exact half, got is even. */
  const nearest = (got: Decimal, n: bigint, d: bigint, exponent: number) => {
    const shift = got.exponent - exponent
    const [gotN, unit] = shift >= 0 ? [got.digits * 10n ** BigInt(shift) * d, 10n ** BigInt(shift) * d] : [got.digits * d, d]
    const exact = shift >= 0 ? n : n * 10n ** BigInt(-shift)
    const off = gotN > exact ? gotN - exact : exact - gotN
    expect(got.digits.toString().length).toBeLessThanOrEqual(35)
    expect(off * 2n <= unit).toBe(true)
    if (off * 2n === unit) expect(got.digits % 2n).toBe(0n)
  }
  fc.assert(
    fc.property(value, value, (a, b) => {
      nearest(multiply(a, b), a.digits * b.digits, 1n, a.exponent + b.exponent)
      nearest(divide(a, b), a.digits, b.digits, a.exponent - b.exponent)
    }),
  )
  // A tie, seen directly: …01.5 goes to the even neighbour, …02.
  expect(multiply(decimal('1.5'), { digits: 10n ** 33n + 1n, exponent: 0 }).digits).toBe(15n * 10n ** 32n + 2n)
})

test('cents round half up', () => {
  fc.assert(
    fc.property(fc.bigInt({ min: 0n, max: 10n ** 12n }), (thousandths) => {
      expect(toUnits({ digits: thousandths, exponent: -3 }, 2)).toBe((thousandths + 5n) / 10n)
    }),
  )
})
