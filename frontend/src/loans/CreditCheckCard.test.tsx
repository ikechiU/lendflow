import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import type { ApplicationDetail, CreditCheck } from '@/api/types'
import { ApiError } from '@/auth/session'
import { applications } from './api'
import { CreditCheckCard } from './CreditCheckCard'

const report = {
  provider: 'Mock Credit Bureau', reference: 'MOCK-1', score: 690, band: 'GOOD', inquiries: 3, monthlyDebt: 730, undeclaredDebt: 310,
  cardUtilizationPercent: 26, latePayments: 0, inCollection: 0, reportedDti: { band: 'AMBER', ratioPercent: 39.4 },
  tradelines: [{ kind: 'PERSONAL', status: 'OPEN', lender: 'Lakeside Loans', openedOn: '2025-06-01', limit: 9000, balance: 7900, monthlyPayment: 310, latePayments: 0 }],
  requestedBy: 'Sam Okafor', pulledOn: '2026-12-17', validUntil: '2027-01-16',
} as unknown as CreditCheck

const application = (creditCheck: CreditCheck | null, canCheckCredit: boolean) =>
  ({ id: 7, monthlyDebtPayments: 420, creditCheck, actions: { canCheckCredit } }) as unknown as ApplicationDetail

afterEach(() => vi.restoreAllMocks())

test('running a check hands the updated application back', async () => {
  const updated = application(report, false)
  const run = vi.spyOn(applications, 'creditCheck').mockResolvedValue(updated)
  const onChange = vi.fn()
  render(<CreditCheckCard application={application(null, true)} onChange={onChange} />)
  await userEvent.click(screen.getByRole('button', { name: 'Run credit check' }))
  expect(run).toHaveBeenCalledWith(7)
  expect(onChange).toHaveBeenCalledWith(updated)
})

test('debts left out of the application are pointed out', () => {
  render(<CreditCheckCard application={application(report, false)} onChange={vi.fn()} />)
  expect(screen.getByText('690')).toBeInTheDocument()
  expect(screen.getByText(/\$310\.00 more than the \$420\.00/)).toBeInTheDocument()
  expect(screen.getByText('39.4%')).toBeInTheDocument()
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
})

test('a person with no file is not shown as a bad risk', () => {
  const none = { ...report, score: null, band: 'UNSCORED', tradelines: [], monthlyDebt: 0, undeclaredDebt: 0 } as unknown as CreditCheck
  render(<CreditCheckCard application={application(none, false)} onChange={vi.fn()} />)
  expect(screen.getByText(/no file for this person/)).toBeInTheDocument()
})

test('a bureau outage shows the server’s message and can be retried', async () => {
  vi.spyOn(applications, 'creditCheck').mockRejectedValue(new ApiError(502, { status: 502, detail: 'The credit bureau didn’t answer.' }))
  render(<CreditCheckCard application={application(null, true)} onChange={vi.fn()} />)
  await userEvent.click(screen.getByRole('button', { name: 'Run credit check' }))
  expect(await screen.findByText('The credit bureau didn’t answer.')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Run credit check' })).toBeEnabled()
})

test('nothing shows when a decided application was never checked', () => {
  const { container } = render(<CreditCheckCard application={application(null, false)} onChange={vi.fn()} />)
  expect(container).toBeEmptyDOMElement()
})
