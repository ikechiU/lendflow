import { TriangleAlert } from 'lucide-react'
import { Alert } from '@/components/ui/alert'

/** Shown wherever visitors can type personal details. */
export function DemoNotice() {
  return (
    <Alert tone="warning" className="flex gap-2">
      <TriangleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
      <p>
        This is a public demo. <strong>Don&rsquo;t enter real personal data.</strong> Everything is wiped and
        reseeded every night at 03:00 UTC.
      </p>
    </Alert>
  )
}
