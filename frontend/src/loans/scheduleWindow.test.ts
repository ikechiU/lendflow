import { scheduleWindow } from './scheduleWindow'

const schedule = (count: number, paid: number) =>
  Array.from({ length: count }, (_, i) => ({ number: i + 1, status: i < paid ? 'PAID' : 'UPCOMING' }))

test('a 12-payment schedule always shows every installment, paid ones included', () => {
  const view = scheduleWindow(schedule(12, 3), false)
  expect(view.rows.map((r) => r.number)).toEqual([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12])
  expect(view.collapsible).toBe(false)
})

test('a long schedule starts two before the next unpaid installment and counts what it hides', () => {
  const view = scheduleWindow(schedule(36, 10), false)
  expect(view.rows.map((r) => r.number)).toEqual([9, 10, 11, 12, 13, 14, 15, 16])
  expect(view.before).toBe(8)
  expect(view.after).toBe(20)
})

test('expanded shows everything', () => {
  expect(scheduleWindow(schedule(36, 10), true).rows).toHaveLength(36)
})
