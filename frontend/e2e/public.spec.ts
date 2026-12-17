import { expect, signIn, test } from './support'

test('the calculator prices a loan without calling the server', async ({ page }) => {
  await page.goto('/')
  await expect(page.getByText('$888.49')).toBeVisible()
  const calls: string[] = []
  page.on('request', (r) => r.url().includes('/api/') && calls.push(r.url()))
  await page.getByLabel('Amount', { exact: true }).fill('20000')
  await expect(page.getByText('$1,776.98')).toBeVisible()
  expect(calls).toEqual([])
})

test('a dark page is dark before the app starts', async ({ page }) => {
  await page.emulateMedia({ colorScheme: 'dark' })
  // Hold the app's own script back: only theme.js has run, as in the moment before the first paint.
  let release = () => {}
  const held = new Promise<void>((resolve) => (release = resolve))
  await page.route('**/assets/index-*.js', async (route) => {
    await held
    await route.continue()
  })
  await page.goto('/', { waitUntil: 'commit' })
  await expect(page.locator('html')).toHaveClass('dark')
  await expect(page.locator('#root')).toBeEmpty()
  release()

  await page.getByRole('button', { name: 'Switch to light theme' }).click()
  await page.unroute('**/assets/index-*.js')
  await page.reload()
  await expect(page.locator('html')).not.toHaveClass('dark')
})

test('signed out, a deep link asks for sign-in and then returns', async ({ page }) => {
  await page.goto('/app/loans')
  await expect(page).toHaveURL(/\/login/)
  await page.getByRole('button', { name: /Continue as Borrower/ }).click()
  await expect(page).toHaveURL(/\/app\/loans$/)
  await page.reload()
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible()
  await expect(page).toHaveURL(/\/app\/loans$/)
})

test('a borrower can’t open staff pages or someone else’s loan', async ({ page }) => {
  await signIn(page, 'Borrower', '/app/dashboard')
  await expect(page.getByText('Your role doesn’t have access to this page.')).toBeVisible()
  await page.goto('/app/loans/1')
  await expect(page.getByText(/doesn’t exist, or you don’t have access/)).toBeVisible()
})
