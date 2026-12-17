import { fireEvent, render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { LoanCalculator } from './LoanCalculator'

const type = (label: string, value: string) => fireEvent.change(screen.getByLabelText(label), { target: { value } })

beforeEach(() => {
  vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new Error('the calculator must not call the server'))))
  render(<LoanCalculator />, { wrapper: MemoryRouter })
})
afterEach(() => {
  expect(fetch).not.toHaveBeenCalled()
  vi.unstubAllGlobals()
})

test('figures change with the inputs at once, without a request', () => {
  expect(screen.getByText('$888.49')).toBeInTheDocument()
  type('Amount', '20000')
  expect(screen.getByText('$1,776.98')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('radio', { name: /Flat/ }))
  expect(screen.getByText('$1,866.67')).toBeInTheDocument()
})

test('the last valid figures stay while a field is being fixed', () => {
  type('Amount', '50')
  expect(screen.getByText('Enter $100 to $1,000,000')).toBeInTheDocument()
  expect(screen.getByText('$888.49')).toBeInTheDocument()
})

test('a loan too small for its term says what to change', () => {
  type('Amount', '100')
  type('Annual interest rate', '100')
  type('Term in months', '360')
  expect(screen.getByRole('alert')).toHaveTextContent('too small for that many payments')
})
