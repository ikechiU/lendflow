import { collectionRate, monthLabel, ratio } from './format'

test('month labels and ratios read naturally', () => {
  expect(monthLabel('2027-01')).toBe('Jan 2027')
  expect(ratio(0.1234)).toBe('12.3%')
  expect(collectionRate(0, 50)).toBeNull()
  expect(collectionRate(200, 150)).toBe(0.75)
})
