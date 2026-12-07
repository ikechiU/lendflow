import type { Product } from '@/api/types'
import { EMPTY_DRAFT, parseAmount, stepErrors, stepOf, toRequest } from './draftForm'

const product = {
  id: 7,
  minAmount: 1000,
  maxAmount: 35000,
  minTerm: 6,
  maxTerm: 60,
  frequency: 'MONTHLY',
} as Product

describe('parseAmount', () => {
  it('reads typed money with symbols and separators', () => {
    expect(parseAmount('$12,500.50')).toBe(12500.5)
    expect(parseAmount(' 800 ')).toBe(800)
  })
  it('returns null for blank or unreadable input', () => {
    expect(parseAmount('')).toBeNull()
    expect(parseAmount('12a')).toBeNull()
  })
})

describe('stepErrors', () => {
  it('needs a product on step 1', () => {
    expect(stepErrors(0, EMPTY_DRAFT, undefined)).toEqual({ productId: 'Choose a product.' })
    expect(stepErrors(0, { ...EMPTY_DRAFT, productId: 7 }, product)).toEqual({})
  })

  it('checks amount and term against the product ranges', () => {
    const values = { ...EMPTY_DRAFT, productId: 7, amount: '500', termCount: '61' }
    expect(stepErrors(1, values, product)).toEqual({
      amount: 'Between $1,000 and $35,000.',
      termCount: 'A whole number from 6 to 60.',
    })
    expect(stepErrors(1, { ...values, amount: '1000.001', termCount: '12.5' }, product)).toMatchObject({
      amount: 'Use whole cents.',
      termCount: expect.any(String),
    })
    expect(stepErrors(1, { ...values, amount: '35,000', termCount: '60' }, product)).toEqual({})
  })

  it('needs income above zero and debts of zero or more', () => {
    const values = { ...EMPTY_DRAFT, productId: 7, monthlyIncome: '0', monthlyDebtPayments: '', housingPayment: '-5' }
    expect(stepErrors(2, values, product)).toEqual({
      employmentStatus: 'Choose one.',
      monthlyIncome: 'Enter an amount above $0.',
      monthlyDebtPayments: 'Enter an amount, or 0 if none.',
      housingPayment: 'Enter $0 or more, in whole cents.',
    })
    expect(
      stepErrors(2, { ...values, employmentStatus: 'EMPLOYED', monthlyIncome: '5,000', monthlyDebtPayments: '0', housingPayment: '1200' }, product),
    ).toEqual({})
  })
})

describe('toRequest', () => {
  it('sends what can be read and leaves out the rest, so partial drafts still save', () => {
    expect(toRequest({ ...EMPTY_DRAFT, productId: 7, amount: '8,000', termCount: 'x', monthlyIncome: '12.345' })).toEqual({
      productId: 7,
      amount: 8000,
      termCount: undefined,
      purpose: undefined,
      employmentStatus: undefined,
      monthlyIncome: undefined,
      monthlyDebtPayments: undefined,
      housingPayment: undefined,
    })
  })
  it('sends nothing before a product is chosen', () => {
    expect(toRequest(EMPTY_DRAFT)).toBeNull()
  })
})

describe('stepOf', () => {
  it('maps server field errors back to their step', () => {
    expect(stepOf('productId')).toBe(0)
    expect(stepOf('termCount')).toBe(1)
    expect(stepOf('housingPayment')).toBe(2)
  })
})
