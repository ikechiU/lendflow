import { allocationText } from './allocationText'

const row = (installmentNumber: number, penalty: number, interest: number, principal: number) => ({
  installmentNumber,
  penalty,
  interest,
  principal,
})

test('a payment reaching a few installments lists each one', () => {
  expect(allocationText({ allocations: [row(1, 15.11, 78.02, 224.16)] })).toBe(
    'Applied to #1: $15.11 late fee, $78.02 interest, $224.16 principal.',
  )
})

test('a payoff reaching many installments is summed', () => {
  const allocations = [row(2, 15.11, 74.07, 225.56), row(3, 0, 0, 226.97), row(4, 0, 0, 228.38), row(5, 0, 0, 229.81)]
  expect(allocationText({ allocations })).toBe('Settled #2–#5: $15.11 late fee, $74.07 interest, $910.72 principal.')
})

test('no allocations, no text', () => {
  expect(allocationText({ allocations: [] })).toBe('')
})
