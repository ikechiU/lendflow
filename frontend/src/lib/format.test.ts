import { day, isoDate } from './format'

test('a bare date is the same day in every time zone', () => {
  expect(day('2027-01-15')).toBe('Jan 15, 2027')
  expect(day('2027-12-31')).toBe('Dec 31, 2027')
  expect(day(null)).toBe('—')
  expect(isoDate(new Date(2027, 0, 5, 23, 59))).toBe('2027-01-05')
})
