import { landingAfterSwitch } from './nav'

test('staff stay on any page their menu has, records included', () => {
  expect(landingAfterSwitch('/app/loans/3', 'ADMIN')).toBeNull()
  expect(landingAfterSwitch('/app/applications/7', 'LOAN_OFFICER')).toBeNull()
  expect(landingAfterSwitch('/app/loans', 'LOAN_OFFICER')).toBeNull()
  expect(landingAfterSwitch('/app', 'ADMIN')).toBeNull()
})

test('a borrower leaves other people’s records for the list', () => {
  expect(landingAfterSwitch('/app/loans/3', 'BORROWER')).toBe('/app/loans')
  expect(landingAfterSwitch('/app/applications/7', 'BORROWER')).toBe('/app/applications')
  expect(landingAfterSwitch('/app/applications', 'BORROWER')).toBeNull()
})

test('sections the new role has no menu entry for go Home', () => {
  expect(landingAfterSwitch('/app/products', 'BORROWER')).toBe('/app')
  expect(landingAfterSwitch('/app/products', 'LOAN_OFFICER')).toBe('/app')
  expect(landingAfterSwitch('/app/apply/4', 'ADMIN')).toBe('/app')
})
