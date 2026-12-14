import { check, DEFAULTS } from './inputs'

test('the defaults are valid and formatting is tolerated', () => {
  expect(check(DEFAULTS)).toEqual({ ok: true, value: { principal: 10000, termCount: 12, annualRatePercent: 12 } })
  expect(check({ ...DEFAULTS, amount: '$25,000.50', rate: '9.5%' })).toMatchObject({
    ok: true,
    value: { principal: 25000.5, annualRatePercent: 9.5 },
  })
})

test('out-of-range values are caught before any request', () => {
  const result = check({ ...DEFAULTS, amount: '50', months: '12.5', rate: '' })
  expect(result.ok).toBe(false)
  if (!result.ok) {
    expect(Object.keys(result.errors).sort()).toEqual(['annualRatePercent', 'principal', 'termCount'])
  }
  expect(check({ ...DEFAULTS, amount: '100.001' }).ok).toBe(false)
})
