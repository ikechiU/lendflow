import { APR_CAP_PERCENT, quote, TooSmallError, type Terms } from './quote'

interface Vector {
  name: string
  input: {
    principal: string
    annualRate: string
    termCount: number
    frequency: Terms['frequency']
    method: Terms['method']
    fee?: { type: 'PERCENT' | 'FLAT'; value: string }
    disbursementDate: string
  }
  expected: Record<'installmentAmount' | 'lastInstallmentAmount' | 'totalInterest' | 'totalOfPayments' | 'fee' | 'netDisbursed' | 'financeCharge' | 'apr', string> & {
    installments: { number: number; dueDate: string; principal: string; interest: string; amount: string; balanceAfter: string }[]
  }
}

// Globs, not imports: the Docker image builds from frontend/ alone, where these files don't exist.
const [vectors] = Object.values(
  import.meta.glob<Vector[]>('../../../shared/finance/golden-vectors.json', { eager: true, import: 'schedules' }),
)
const [serverSettings] = Object.values(
  import.meta.glob<string>('../../../backend/src/main/resources/application.properties', { eager: true, query: '?raw', import: 'default' }),
)

/** "0.0999" as a fraction is "9.99" percent, without going through a float. */
function toPercent(fraction: string): string {
  const [whole, decimals = ''] = fraction.split('.')
  const padded = decimals.padEnd(2, '0')
  return `${Number(whole + padded.slice(0, 2))}.${padded.slice(2) || '0'}`
}

const terms = ({ annualRate, fee, ...rest }: Vector['input']): Terms => ({
  ...rest,
  annualRatePercent: toPercent(annualRate),
  fee: fee && { type: fee.type, value: fee.type === 'PERCENT' ? toPercent(fee.value) : fee.value },
})

test('the shared golden vectors are found', () => {
  expect(vectors.length).toBeGreaterThanOrEqual(12)
})

test.each(vectors)('golden vector: $name', ({ input, expected }) => {
  const q = quote(terms(input))
  expect({
    installmentAmount: q.installmentAmount.toFixed(2),
    lastInstallmentAmount: q.installments.at(-1)!.amount.toFixed(2),
    totalInterest: q.totalInterest.toFixed(2),
    totalOfPayments: q.totalOfPayments.toFixed(2),
    fee: q.fee.toFixed(2),
    netDisbursed: q.netDisbursed.toFixed(2),
    financeCharge: q.totalCostOfBorrowing.toFixed(2),
    apr: (q.aprPercent / 100).toFixed(6),
  }).toEqual(Object.fromEntries(Object.entries(expected).filter(([key]) => key !== 'installments')))

  const rows = q.installments.map((r) => ({
    number: r.number,
    dueDate: r.dueDate,
    principal: r.principal.toFixed(2),
    interest: r.interest.toFixed(2),
    amount: r.amount.toFixed(2),
    balanceAfter: r.balanceAfter.toFixed(2),
  }))
  // Long schedules list only some of their rows.
  for (const row of expected.installments) expect(rows[row.number - 1]).toEqual(row)
})

const base: Terms = {
  principal: '10000', annualRatePercent: '12', termCount: 12, frequency: 'MONTHLY', method: 'REDUCING_BALANCE', disbursementDate: '2027-01-15',
}

test('an amount too small for its term is refused, as on the server', () => {
  expect(() => quote({ ...base, principal: '100', annualRatePercent: '100', termCount: 360 })).toThrow(TooSmallError)
})

test('the APR warning uses the server’s cap', () => {
  expect(/^app\.finance\.apr-warning-cap=(.+)$/m.exec(serverSettings)?.[1]).toBe(String(APR_CAP_PERCENT / 100))
  expect(quote({ ...base, annualRatePercent: '34.9' }).aprExceedsCap).toBe(false)
  expect(quote({ ...base, annualRatePercent: '36' }).aprExceedsCap).toBe(true)
})
