import AxeBuilder from '@axe-core/playwright'
import { expect, test as base, type Page } from '@playwright/test'

export type Role = 'Borrower' | 'Loan Officer' | 'Admin'
const API_ROLE: Record<Role, string> = { Borrower: 'BORROWER', 'Loan Officer': 'LOAN_OFFICER', Admin: 'ADMIN' }

/** Every test also fails on a script error, or on anything the Content-Security-Policy blocks. */
export const test = base.extend<{ noPageErrors: void }>({
  noPageErrors: [
    async ({ page }, use) => {
      const problems: string[] = []
      page.on('pageerror', (e) => problems.push(e.message))
      page.on('console', (m) => m.text().includes('Content Security Policy') && problems.push(m.text()))
      await use()
      expect(problems).toEqual([])
    },
    { auto: true },
  ],
})
export { expect }

/** Signs in through the API, waiting if the limit of 10 demo logins a minute is reached. */
async function demoLogin(page: Page, role: Role): Promise<string> {
  let token = ''
  await expect(async () => {
    const response = await page.request.post('/api/v1/auth/demo-login', { data: { role: API_ROLE[role] } })
    expect(response.status()).toBe(200)
    token = (await response.json()).accessToken
  }).toPass({ intervals: [1_000, 10_000], timeout: 75_000 })
  return token
}

export async function signIn(page: Page, role: Role, path = '/app') {
  await demoLogin(page, role)
  await page.goto(path)
}

/** Fresh demo data on today's date, whatever an earlier run left behind. */
export async function resetDemo(page: Page) {
  const token = await demoLogin(page, 'Admin')
  const response = await page.request.post('/api/v1/demo/reset', { headers: { Authorization: `Bearer ${token}` } })
  expect(response.status()).toBe(200)
}

export async function viewAs(page: Page, role: Role) {
  const button = page.getByRole('group', { name: 'View as' }).getByRole('button', { name: role, exact: true })
  await button.click()
  await expect(button).toHaveAttribute('aria-pressed', 'true')
}

export async function openMenu(page: Page, item: string) {
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: item, exact: true }).click()
}

export const card = (page: Page, heading: string) =>
  page.locator('div.rounded-xl').filter({ has: page.getByRole('heading', { name: heading, exact: true }) })

/** WCAG 2.2 A and AA, as far as a machine can check, in both themes; and no sideways scrolling. */
export async function checkAccessibility(page: Page, path: string) {
  await page.goto(path)
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page.getByRole('status', { name: /^Loading/ })).toHaveCount(0)
  for (const colorScheme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme, reducedMotion: 'reduce' })
    await expect(page.locator('html')).toHaveClass(colorScheme === 'dark' ? 'dark' : '')
    // Let colour transitions finish, or axe measures a colour halfway.
    await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => null))))
    const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()
    const found = violations.flatMap((v) => v.nodes.map((n) => `${v.id}: ${n.target.join(' ')} (${n.failureSummary?.split('\n')[1]?.trim()})`))
    expect.soft(found, `${path} in ${colorScheme}`).toEqual([])
  }
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: null })
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)
  expect.soft(overflow, `${path} scrolls sideways`).toBeLessThanOrEqual(0)
}
