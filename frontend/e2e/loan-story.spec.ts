import { card, checkAccessibility, expect, openMenu, resetDemo, signIn, test, viewAs } from './support'

test.beforeEach(({ page }) => resetDemo(page))

test('a loan from application to collections, through all three roles', async ({ page }) => {
  test.slow()
  await page.context().clearCookies()

  await test.step('the borrower applies', async () => {
    await page.goto('/')
    await page.getByRole('link', { name: 'Try the live demo' }).click()
    await page.getByRole('button', { name: /Continue as Borrower/ }).click()
    await openMenu(page, 'Apply')
    await page.getByRole('radio', { name: /Personal loan/ }).check()
    await page.getByRole('button', { name: 'Continue' }).click()

    await page.getByLabel('Amount', { exact: true }).fill('5000')
    await page.getByLabel('Term (months)').fill('24')
    await expect(page.getByText('$237.69')).toBeVisible()
    await page.getByRole('button', { name: 'Continue' }).click()

    await page.getByLabel('Employment').selectOption({ label: 'Employed' })
    await page.getByLabel('Gross monthly income').fill('5400')
    await page.getByLabel('Other debt payments per month').fill('350')
    await page.getByLabel('Rent or mortgage per month').fill('1450')
    await page.getByRole('button', { name: 'Continue' }).click()

    await expect(page.getByRole('meter', { name: 'Debt-to-income ratio' })).toHaveAttribute('aria-valuetext', /^37\.7%/)
    await page.getByRole('button', { name: 'Submit application' }).click()
    await expect(page.getByText('Application submitted.')).toBeVisible()
  })

  await test.step('the officer checks credit and approves', async () => {
    await viewAs(page, 'Loan Officer')
    await page.getByRole('button', { name: 'Run credit check' }).click()
    await expect(card(page, 'Credit check')).toContainText('Excellent')
    await page.getByRole('button', { name: 'Approve', exact: true }).click()
    await expect(card(page, 'Decision')).toContainText('Approved by Sam Okafor')
  })

  await test.step('the money is paid out', async () => {
    await page.getByRole('button', { name: /^Disburse \$/ }).click()
    await expect(page.getByText(/^Disbursed .* to Jordan Avery/)).toBeVisible()
  })

  await test.step('a payment is recorded against the first installment', async () => {
    await page.getByRole('button', { name: 'Next due $237.69' }).click()
    await page.getByRole('button', { name: 'Record payment' }).click()
    await expect(page.locator('dl').filter({ hasText: 'Paid to date' })).toContainText('$237.69')
  })

  const loan = new URL(page.url()).pathname

  await test.step('the admin moves time on and the loan goes to collections', async () => {
    await viewAs(page, 'Admin')
    await openMenu(page, 'Home')
    await page.getByRole('button', { name: '+90 days' }).click()
    await expect(page.getByText(/^Moved to /)).toBeVisible()
    await openMenu(page, 'Collections')
    await page.locator(`main a[href="${loan}"]`).first().click()
    await expect(page.getByText(/^Overdue · \d+ days$/).filter({ visible: true }).first()).toBeVisible()
  })

  await test.step('the borrower sees what is late, and a reminder', async () => {
    await viewAs(page, 'Borrower')
    await expect(page.getByText(/^Overdue · \d+ days$/).filter({ visible: true }).first()).toBeVisible()
    await openMenu(page, 'Home')
    await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: /^Inbox/ }).click()
    await expect(page.locator(`main a[href="${loan}"]`).first()).toBeVisible()
  })
})

test('a large loan needs two different approvers', async ({ page }) => {
  await page.goto('/app/applications')
  const open = async (name: string) =>
    page.locator('main tr, main li').filter({ hasText: name }).filter({ visible: true }).getByRole('link').first().click()

  await viewAs(page, 'Loan Officer')
  await open('Avery Nguyen')
  await page.getByRole('button', { name: 'Run credit check' }).click()
  await expect(page.getByText(/\$310\.00 more than the \$420\.00/)).toBeVisible()
  const path = new URL(page.url()).pathname
  await checkAccessibility(page, path)
  await page.getByRole('button', { name: 'Approve (1 of 2)' }).click()
  await expect(page.getByText(/second decision must come from someone else/)).toBeVisible()
  await expect(page.getByRole('button', { name: /^Approve/ })).toHaveCount(0)
  await checkAccessibility(page, path)

  await viewAs(page, 'Admin')
  await page.getByRole('button', { name: 'Approve', exact: true }).click()
  await expect(card(page, 'Decision')).toContainText('Approved by Morgan Chen')
})

test('staff find a borrower in a large loan book', async ({ page }) => {
  await signIn(page, 'Loan Officer')
  await openMenu(page, 'Loans')
  await expect(page.getByText(/Page 1 of \d+/)).toBeVisible()
  await page.getByRole('searchbox', { name: 'Find a borrower' }).fill('jordan avery')
  await expect(page).toHaveURL(/q=jordan/)
  await expect(page.getByText(/Page 1 of/)).toHaveCount(0)
  const loans = page.locator('main a[href^="/app/loans/"]:visible')
  await expect(loans).toHaveCount(1)
  await loans.click()
  await expect(page.locator('main')).toContainText('Jordan Avery')
})
