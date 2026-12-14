import type { NotificationItem } from '@/api/types'
import { unseen } from './inbox'

const item = (id: number, read = false): NotificationItem => ({
  id,
  kind: 'PAYMENT_DUE_SOON',
  title: `Reminder ${id}`,
  body: '',
  loanId: 1,
  businessDate: '2027-01-01',
  read,
  createdAt: '2027-01-01T00:00:00Z',
})

test('only unread reminders newer than the last one shown, oldest first', () => {
  expect(unseen([item(5), item(4, true), item(3), item(2)], 2).map((n) => n.id)).toEqual([3, 5])
})
