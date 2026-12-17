import { Moon, Sun } from 'lucide-react'
import { setTheme, useTheme } from '@/lib/theme'
import { Button } from './ui/button'

export function ThemeToggle({ className }: { className?: string }) {
  const next = useTheme() === 'dark' ? 'light' : 'dark'
  const label = `Switch to ${next} theme`
  return (
    <Button type="button" variant="outline" size="sm" className={className} aria-label={label} title={label} onClick={() => setTheme(next)}>
      {next === 'dark' ? <Moon aria-hidden="true" /> : <Sun aria-hidden="true" />}
    </Button>
  )
}
