import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type { EmailStatus, LinkResult, Outbox } from '@/api/types'

export const notifications = {
  outbox: () => unwrap<Outbox>(api.GET('/api/v1/notifications')),
  markRead: () => unwrap<Outbox>(api.POST('/api/v1/notifications/read')),
}

export const email = {
  status: () => unwrap<EmailStatus>(api.GET('/api/v1/me/email')),
  resend: () => unwrap<EmailStatus>(api.POST('/api/v1/me/email/confirmation')),
  setReminders: (enabled: boolean) => unwrap<EmailStatus>(api.PUT('/api/v1/me/email/reminders', { body: { enabled } })),
  /** Demo visitors: the shared demo borrower's reminders, at the visitor's own address. */
  subscribe: (address: string) => unwrap<{ message: string }>(api.POST('/api/v1/reminders/email', { body: { email: address } })),
  confirm: (token: string) => unwrap<LinkResult>(api.POST('/api/v1/email/confirm', { body: { token } })),
  unsubscribe: (token: string) => unwrap<LinkResult>(api.POST('/api/v1/email/unsubscribe', { body: { token } })),
}
