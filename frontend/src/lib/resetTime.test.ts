import { resetTimeMountain } from './resetTime'

test('summer shows MDT', () => {
  expect(resetTimeMountain(undefined, new Date('2027-07-01T12:00:00Z'))).toBe('4:00 AM MDT')
})

test('winter shows MST', () => {
  expect(resetTimeMountain(undefined, new Date('2026-12-14T12:00:00Z'))).toBe('3:00 AM MST')
})

test('uses the server’s next reset when given', () => {
  expect(resetTimeMountain('2027-03-15T10:00:00Z')).toBe('4:00 AM MDT')
})
