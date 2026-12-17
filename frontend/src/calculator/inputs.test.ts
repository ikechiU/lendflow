import { check, DEFAULTS } from './inputs'

test('the defaults are valid and formatting is tolerated', () => {
  expect(check(DEFAULTS)).toEqual({ ok: true, value: { principal: '10000', termCount: 12, annualRatePercent: '12' } })
  expect(check({ ...DEFAULTS, amount: '$25,000.50', rate: '9.5%' })).toMatchObject({
    ok: true,
    value: { principal: '25000.5', annualRatePercent: '9.5' },
  })
})

test('out-of-range values are caught', () => {
  const result = check({ ...DEFAULTS, amount: '50', months: '12.5', rate: '' })
  expect(result.ok).toBe(false)
  if (!result.ok) {
    expect(Object.keys(result.errors).sort()).toEqual(['annualRatePercent', 'principal', 'termCount'])
  }
  expect(check({ ...DEFAULTS, amount: '100.001' }).ok).toBe(false)
})

test('every amount in whole cents is accepted, however a float would round it', () => {
  // 128.02 * 100 is 12802.000000000002, which an earlier check took for a fraction of a cent.
  expect(check({ ...DEFAULTS, amount: '128.02' })).toMatchObject({ ok: true, value: { principal: '128.02' } })
  expect(check({ ...DEFAULTS, amount: '1,001.10', rate: '.5', months: '24.' })).toEqual({
    ok: true,
    value: { principal: '1001.1', termCount: 24, annualRatePercent: '0.5' },
  })
})

test('text that is not a plain number, or is too precise, is refused', () => {
  for (const amount of ['1e3', '-500', '.', '1.2.3', 'abc']) expect(check({ ...DEFAULTS, amount }).ok).toBe(false)
  expect(check({ ...DEFAULTS, rate: '12.12345' }).ok).toBe(false)
})
