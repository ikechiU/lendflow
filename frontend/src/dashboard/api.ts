import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type { Dashboard } from '@/api/types'

export const dashboardApi = {
  get: () => unwrap<Dashboard>(api.GET('/api/v1/dashboard')),
}
