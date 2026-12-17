import { checkAccessibility, expect, resetDemo, signIn, test, viewAs, type Role } from './support'

test('public pages', async ({ page }) => {
  for (const path of ['/', '/login', '/register', '/does-not-exist']) await checkAccessibility(page, path)
})

const PAGES: Record<Role, string[]> = {
  Borrower: ['/app', '/app/loans', '/app/applications', '/app/apply', '/app/inbox'],
  'Loan Officer': ['/app/applications', '/app/loans?tab=all'],
  Admin: ['/app', '/app/dashboard', '/app/collections', '/app/products'],
}
// Ids change with every reset, so detail pages are the first links on a list page.
const DETAILS = /^\/app\/(loans|applications)\/\d+$/

test('signed-in pages', async ({ page }) => {
  test.slow()
  await resetDemo(page)
  await signIn(page, 'Borrower')
  for (const [role, paths] of Object.entries(PAGES) as [Role, string[]][]) {
    await viewAs(page, role)
    for (const path of paths) {
      await checkAccessibility(page, path)
      const links = await page.locator('main a').evaluateAll((all) => all.map((a) => a.getAttribute('href') ?? ''))
      const details = [...new Set(links.filter((href) => DETAILS.test(href)))].slice(0, 3)
      if (/^\/app\/(loans|applications)/.test(path)) expect(details.length).toBeGreaterThan(0)
      if (role !== 'Admin') for (const detail of details) await checkAccessibility(page, detail)
    }
  }
})
