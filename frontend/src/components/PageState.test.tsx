import { render, screen } from '@testing-library/react'
import { ApiError } from '@/auth/session'
import { LoadError } from './PageState'

test('a page the role can’t see says so and offers no retry', () => {
  render(<LoadError error={new ApiError(403, { status: 403 })} onRetry={() => undefined} />)
  expect(screen.getByText('Your role doesn’t have access to this page.')).toBeInTheDocument()
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
})

test('a failed request still offers a retry', () => {
  render(<LoadError error={new TypeError('Failed to fetch')} onRetry={() => undefined} />)
  expect(screen.getByText(/Check your connection/)).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
})
