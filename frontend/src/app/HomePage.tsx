import { useSession } from '@/auth/useSession'
import { Alert } from '@/components/ui/alert'
import { useEmailStatus } from '@/notify/useEmailStatus'
import { roleLabel } from '@/auth/roles'
import { Link } from 'react-router'
import { buttonVariants } from '@/components/ui/button-variants'
import { Card } from '@/components/ui/card'
import { TimeMachinePanel } from './TimeMachinePanel'

const START: Record<string, { title: string; text: string; to: string; cta: string }[]> = {
  BORROWER: [
    { title: 'Apply for a loan', text: 'Four steps. See your payment, APR and schedule before you submit.', to: '/app/apply', cta: 'Start an application' },
    { title: 'Your loans', text: 'What is left to pay, when the next payment is due, and where each payment went.', to: '/app/loans', cta: 'View loans' },
    { title: 'Your applications', text: 'Drafts, submitted applications and decisions.', to: '/app/applications', cta: 'View applications' },
  ],
  LOAN_OFFICER: [
    {
      title: 'Review the queue',
      text: 'Approve or decline with a note. Above your limit, your approval is the first of two.',
      to: '/app/applications',
      cta: 'Open the queue',
    },
    {
      title: 'Disburse and collect',
      text: 'Pay out approved applications and record payments. The Overdue tab lists loans past due.',
      to: '/app/applications?tab=approved',
      cta: 'Approved, ready to disburse',
    },
  ],
  ADMIN: [
    { title: 'Second approvals', text: 'Applications an officer approved above their limit wait for you.', to: '/app/applications?tab=second', cta: 'Review second approvals' },
    { title: 'Loan products', text: 'Rates, fees, ranges and late fees for new applications.', to: '/app/products', cta: 'Manage products' },
    { title: 'Loans in arrears', text: 'Taylor is a month behind and Quinn has missed two weekly payments. Use the time machine below to see more go overdue.', to: '/app/loans?tab=overdue', cta: 'Open overdue loans' },
  ],
}

const NEXT_UP: Record<string, string[]> = {
  BORROWER: ['An early payoff quote', 'A loan calculator on the landing page'],
  LOAN_OFFICER: ['Collections queue by days past due', 'An early payoff quote for borrowers'],
  ADMIN: ['A mock credit bureau check on applications', 'A dark theme'],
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
      {user.role === 'BORROWER' && !user.demo && <ConfirmEmailPrompt />}
      <div className="grid gap-4 md:grid-cols-2">
        {(START[user.role] ?? []).map((item) => (
          <Card key={item.to} className="flex flex-col gap-3 p-6">
            <h2 className="text-lg font-semibold">{item.title}</h2>
            <p className="flex-1 text-sm text-muted-foreground">{item.text}</p>
            <Link to={item.to} className={buttonVariants({ variant: 'brand', className: 'self-start' })}>
              {item.cta}
            </Link>
          </Card>
        ))}
      </div>
      {user.role === 'ADMIN' && user.demo && <TimeMachinePanel />}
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

/** Registered borrowers get reminders by email only once they confirm their address. */
function ConfirmEmailPrompt() {
  const status = useEmailStatus(true)
  if (!status || status.confirmed) return null
  return (
    <Alert tone="warning" className="flex flex-wrap items-center justify-between gap-3">
      <span>Confirm your email to get payment reminders. We sent a link to {status.email}.</span>
      <Link to="/app/inbox" className={buttonVariants({ variant: 'outline', size: 'sm' })}>
        Resend or change settings
      </Link>
    </Alert>
  )
}
