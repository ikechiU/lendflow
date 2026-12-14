/** Small count badge for the Inbox menu item. */
export function UnreadBadge({ count }: { count: number }) {
  if (count <= 0) return null
  return (
    <span className="ml-1.5 inline-flex min-w-5 items-center justify-center rounded-full bg-brand px-1.5 text-xs font-medium text-brand-foreground">
      {count > 9 ? '9+' : count}
      <span className="sr-only"> unread</span>
    </span>
  )
}
