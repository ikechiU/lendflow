import { captureException, dedupeIntegration, eventFiltersIntegration, init, linkedErrorsIntegration } from '@sentry/browser'

/**
 * Starts Sentry. Only ever imported on demand by errorReports, so no visitor downloads it unless
 * something has broken. Sends the error, the page's path and the browser; nothing about the person.
 */
init({
  dsn: import.meta.env.VITE_SENTRY_DSN,
  release: import.meta.env.VITE_RELEASE || undefined,
  environment: 'production',
  // The defaults also record clicks, requests and page addresses with their query strings, which hold
  // email link tokens and borrower searches.
  defaultIntegrations: false,
  integrations: [eventFiltersIntegration(), linkedErrorsIntegration(), dedupeIntegration()],
  dataCollection: { userInfo: false, cookies: false, httpHeaders: false, httpBodies: [], urlQueryParams: false },
  // Errors thrown by browser extensions are not ours.
  denyUrls: [/^[\w-]+-extension:\/\//],
  beforeSend: (event) => ({
    ...event,
    request: { url: location.origin + location.pathname, headers: { 'User-Agent': navigator.userAgent } },
  }),
})

export { captureException }
