import { useSession } from '@/auth/useSession'
import { roleLabel } from '@/auth/roles'
import { Card } from '@/components/ui/card'

const NEXT_UP: Record<string, string[]> = {
  BORROWER: ['Apply for a loan in four steps', 'See your repayment schedule and APR', 'Pay an installment by card'],
  LOAN_OFFICER: ['Review the application queue', 'Approve or decline with a note', 'Record repayments'],
  ADMIN: ['Give second approvals above an officer’s limit', 'Watch PAR on the dashboard', 'Fast-forward the time machine'],
}

export function HomePage() {
  const { user } = useSession()
  if (!user) return null
  const money = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' })
  return (
    <div className="space-y-6">
      <header className="space-y-1">
        <p className="text-sm font-medium text-brand">{roleLabel(user.role)}</p>
        <h1 className="text-3xl font-semibold">Welcome, {user.fullName.split(' ')[0]}</h1>
      </header>
      <div className="grid gap-4 md:grid-cols-2">
        <Card className="space-y-3 p-6">
          <h2 className="text-lg font-semibold">Your account</h2>
          <dl className="grid grid-cols-[auto_1fr] gap-x-6 gap-y-2 text-sm">
            <dt className="text-muted-foreground">Email</dt>
            <dd>{user.email}</dd>
            <dt className="text-muted-foreground">Role</dt>
            <dd>{roleLabel(user.role)}</dd>
            {user.role !== 'BORROWER' && (
              <>
                <dt className="text-muted-foreground">Approval limit</dt>
                <dd className="font-mono">{money.format(user.approvalLimit)}</dd>
              </>
            )}
          </dl>
        </Card>
        <Card className="space-y-3 p-6">
          <h2 className="text-lg font-semibold">Coming next</h2>
          <ul className="list-disc space-y-1 pl-5 text-sm text-muted-foreground">
            {(NEXT_UP[user.role] ?? []).map((item) => (
              <li key={item}>{item}</li>
            ))}
          </ul>
        </Card>
      </div>
    </div>
  )
}
