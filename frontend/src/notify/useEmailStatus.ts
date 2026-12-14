import { useEffect, useState } from 'react'
import type { EmailStatus } from '@/api/types'
import { email } from './api'

/** Whether the signed-in user's reminder address is confirmed; null until loaded or when disabled. */
export function useEmailStatus(enabled: boolean): EmailStatus | null {
  const [status, setStatus] = useState<EmailStatus | null>(null)
  useEffect(() => {
    if (!enabled) return
    let live = true
    email.status().then(
      (s) => live && setStatus(s),
      () => undefined,
    )
    return () => {
      live = false
    }
  }, [enabled])
  return status
}
