import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { SearchBox } from './SearchBox'

beforeEach(() => {
  vi.useFakeTimers()
})

afterEach(() => {
  vi.useRealTimers()
})

const box = () => screen.getByRole('searchbox', { name: 'Find a borrower' })

it('searches once, after typing pauses', () => {
  const onSearch = vi.fn()
  render(<SearchBox label="Find a borrower" value="" onSearch={onSearch} />)
  fireEvent.change(box(), { target: { value: 'ta' } })
  act(() => vi.advanceTimersByTime(100))
  fireEvent.change(box(), { target: { value: 'taylor ' } })
  act(() => vi.advanceTimersByTime(1000))
  expect(onSearch.mock.calls).toEqual([['taylor']])
})

it('follows a search changed from outside, and leaves typing alone when its own search is applied', () => {
  const onSearch = vi.fn()
  const { rerender } = render(<SearchBox label="Find a borrower" value="taylor" onSearch={onSearch} />)
  rerender(<SearchBox label="Find a borrower" value="" onSearch={onSearch} />)
  expect(box()).toHaveValue('')

  fireEvent.change(box(), { target: { value: 'quinn ' } })
  rerender(<SearchBox label="Find a borrower" value="quinn" onSearch={onSearch} />)
  expect(box()).toHaveValue('quinn ')
  act(() => vi.advanceTimersByTime(1000))
  expect(onSearch).not.toHaveBeenCalled()
})
