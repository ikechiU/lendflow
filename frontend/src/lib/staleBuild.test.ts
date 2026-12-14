import { isStaleBuildError, reloadForNewBuild } from './staleBuild'

test('recognises a missing build file in each browser', () => {
  expect(isStaleBuildError(new TypeError('Failed to fetch dynamically imported module: https://x/assets/A-1.js'))).toBe(true)
  expect(isStaleBuildError(new TypeError('error loading dynamically imported module: https://x/assets/A-1.js'))).toBe(true)
  expect(isStaleBuildError(new TypeError('Importing a module script failed.'))).toBe(true)
  expect(isStaleBuildError(new Error('Loan not found'))).toBe(false)
})

test('reloads once, then not again within 30 seconds', () => {
  const reload = vi.fn()
  sessionStorage.clear()
  expect(reloadForNewBuild(1_000_000, sessionStorage, reload)).toBe(true)
  expect(reloadForNewBuild(1_010_000, sessionStorage, reload)).toBe(false)
  expect(reloadForNewBuild(1_040_000, sessionStorage, reload)).toBe(true)
  expect(reload).toHaveBeenCalledTimes(2)
})
