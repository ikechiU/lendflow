import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
// The script that runs before the app, as the browser gets it.
import themeScript from '../../public/theme.js?raw'
import { currentTheme, THEME_KEY, watchTheme } from '@/lib/theme'
import { ThemeToggle } from './ThemeToggle'

const isDark = () => document.documentElement.classList.contains('dark')

function deviceIs(theme: 'light' | 'dark') {
  vi.stubGlobal('matchMedia', () => ({ matches: theme === 'dark', addEventListener: vi.fn() }))
}

beforeEach(() => {
  localStorage.clear()
  document.documentElement.className = ''
})
afterEach(() => vi.unstubAllGlobals())

test('switching is remembered, and switching back follows the device again', async () => {
  deviceIs('light')
  render(<ThemeToggle />)
  await userEvent.click(screen.getByRole('button', { name: 'Switch to dark theme' }))
  expect(isDark()).toBe(true)
  expect(localStorage.getItem(THEME_KEY)).toBe('dark')

  await userEvent.click(screen.getByRole('button', { name: 'Switch to light theme' }))
  expect(isDark()).toBe(false)
  expect(localStorage.getItem(THEME_KEY)).toBeNull()
})

test('a light choice wins over a dark device', async () => {
  deviceIs('dark')
  render(<ThemeToggle />)
  await userEvent.click(screen.getByRole('button', { name: 'Switch to light theme' }))
  expect(isDark()).toBe(false)
  expect(localStorage.getItem(THEME_KEY)).toBe('light')
})

test('the switch still works when storage is blocked', async () => {
  deviceIs('light')
  const blocked = () => {
    throw new Error('blocked')
  }
  vi.stubGlobal('localStorage', { getItem: blocked, setItem: blocked, removeItem: blocked })
  render(<ThemeToggle />)
  await userEvent.click(screen.getByRole('button', { name: 'Switch to dark theme' }))
  expect(isDark()).toBe(true)
  await userEvent.click(screen.getByRole('button', { name: 'Switch to light theme' }))
  expect(isDark()).toBe(false)
})

test('follows the device and other tabs while the page is open', () => {
  const device = { matches: false, addEventListener: vi.fn() }
  vi.stubGlobal('matchMedia', () => device)
  watchTheme()
  expect(isDark()).toBe(false)

  device.matches = true
  device.addEventListener.mock.calls[0][1]()
  expect(isDark()).toBe(true)

  // Another tab picks light.
  localStorage.setItem(THEME_KEY, 'light')
  window.dispatchEvent(new StorageEvent('storage', { key: THEME_KEY }))
  expect(isDark()).toBe(false)
})

test.each([
  [null, 'light'],
  [null, 'dark'],
  ['dark', 'light'],
  ['light', 'dark'],
  ['nonsense', 'dark'],
] as const)('the startup script agrees with the app: saved %s on a %s device', (saved, device) => {
  deviceIs(device)
  if (saved) localStorage.setItem(THEME_KEY, saved)
  new Function(themeScript)()
  expect(isDark()).toBe(currentTheme() === 'dark')
})
