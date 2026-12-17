import { Search } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Input } from '@/components/ui/input'

const DELAY_MS = 250

/** Filters a list as you type, once typing pauses. `value` is the search already applied. */
export function SearchBox({ label, value, onSearch }: { label: string; value: string; onSearch: (text: string) => void }) {
  const [text, setText] = useState(value)
  const [applied, setApplied] = useState(value)
  const search = useRef(onSearch)

  // The search changed from outside (back button, a menu link): show that one.
  if (value !== applied) {
    setApplied(value)
    if (value !== text.trim()) setText(value)
  }

  useEffect(() => {
    search.current = onSearch
  })

  useEffect(() => {
    if (text.trim() === value) return
    const timer = setTimeout(() => search.current(text.trim()), DELAY_MS)
    return () => clearTimeout(timer)
  }, [text, value])

  return (
    <div className="relative w-full sm:w-64">
      <Search aria-hidden="true" className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-muted-foreground" />
      <Input
        type="search"
        aria-label={label}
        placeholder={label}
        autoComplete="off"
        maxLength={80}
        value={text}
        onChange={(e) => setText(e.target.value)}
        className="pl-9"
      />
    </div>
  )
}
