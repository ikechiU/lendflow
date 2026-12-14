import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type { AuthResponse, DemoClock, TravelResult } from '@/api/types'

/** The demo's business date, time machine and reset (demo profile only). */
export const demoApi = {
  clock: () => unwrap<DemoClock>(api.GET('/api/v1/demo/clock')),
  travel: (days: number) => unwrap<TravelResult>(api.POST('/api/v1/demo/time-machine', { body: { days } })),
  /** Wipes and reseeds the demo. Returns a session for the new demo admin. */
  reset: () => unwrap<AuthResponse>(api.POST('/api/v1/demo/reset')),
}
