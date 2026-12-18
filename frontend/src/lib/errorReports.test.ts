import { ApiError } from '@/auth/session'

const captureException = vi.fn()
vi.mock('@/lib/sentry', () => ({ captureException }))

/** A fresh module per test: the per-page limit is module state. */
async function load(dsn: string, hostname = 'lendflow.ikechi.dev') {
  vi.resetModules()
  vi.stubEnv('VITE_SENTRY_DSN', dsn)
  vi.stubGlobal('location', { ...window.location, hostname })
  return import('@/lib/errorReports')
}

const settle = () => new Promise((resolve) => setTimeout(resolve, 20))

describe('error reports', () => {
  beforeEach(() => captureException.mockClear())
  afterEach(() => {
    vi.unstubAllEnvs()
    vi.unstubAllGlobals()
  })

  it('sends a bug', async () => {
    const { reportError } = await load('https://key@o1.ingest.sentry.io/1')
    const error = new TypeError('x is undefined')
    reportError(error)
    await vi.waitFor(() => expect(captureException).toHaveBeenCalledExactlyOnceWith(error))
  })

  it('sends nothing without a DSN, or on localhost', async () => {
    ;(await load('')).reportError(new Error('boom'))
    ;(await load('https://key@o1.ingest.sentry.io/1', 'localhost')).reportError(new Error('boom'))
    await settle()
    expect(captureException).not.toHaveBeenCalled()
  })

  it('stops after a few reports from one page', async () => {
    const { reportError } = await load('https://key@o1.ingest.sentry.io/1')
    for (let i = 0; i < 50; i++) reportError(new Error(`boom ${i}`))
    await settle()
    expect(captureException).toHaveBeenCalledTimes(5)
  })

  it('skips API answers, new deploys, dropped connections and values that are not errors', async () => {
    const { isBug } = await import('@/lib/errorReports')
    expect(isBug(new Error('boom'))).toBe(true)
    expect(isBug(new TypeError('Failed to fetch dynamically imported module: /assets/LoanPage-x.js'))).toBe(false)
    expect(isBug(new TypeError('Failed to fetch'))).toBe(false)
    expect(isBug(undefined)).toBe(false)
  })

  it('skips API errors', async () => {
    vi.resetModules()
    const session = await import('@/auth/session')
    const { isBug } = await import('@/lib/errorReports')
    expect(isBug(new session.ApiError(404, { status: 404 } as ApiError['problem']))).toBe(false)
  })
})
