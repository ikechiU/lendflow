import { ArrowRight, BookOpen } from 'lucide-react'
import { Link } from 'react-router'
import { Logo } from '@/components/Logo'
import { ThemeToggle } from '@/components/ThemeToggle'
import { buttonVariants } from '@/components/ui/button-variants'
import { LoanCalculator } from '@/calculator/LoanCalculator'

export function LandingPage() {
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="mx-auto flex w-full max-w-6xl items-center justify-between px-4 py-5 sm:px-6">
        <Logo />
        <div className="flex items-center gap-2">
          <ThemeToggle />
          <Link to="/login" className={buttonVariants({ variant: 'outline', size: 'sm' })}>
            Sign in
          </Link>
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col justify-center gap-8 px-4 py-16 sm:px-6">
        <div className="max-w-3xl space-y-5">
          <p className="text-sm font-medium uppercase tracking-wide text-brand">Loan origination and servicing</p>
          <h1 className="text-4xl font-semibold leading-tight sm:text-6xl">
            Apply, approve and collect, with money math you can check.
          </h1>
          <p className="max-w-2xl text-lg text-muted-foreground">
            Online applications, maker-checker approvals, flat and reducing-balance schedules, Stripe repayments and
            portfolio-at-risk analytics. Walk the whole story as a borrower, officer and admin in under three minutes.
          </p>
        </div>
        <div className="flex flex-wrap gap-3">
          <Link to="/login" className={buttonVariants({ size: 'lg' })}>
            Try the live demo
            <ArrowRight aria-hidden="true" />
          </Link>
          <a href="/api/docs" className={buttonVariants({ variant: 'outline', size: 'lg' })}>
            <BookOpen aria-hidden="true" />
            API docs
          </a>
        </div>
        <section aria-labelledby="calculator-heading" className="space-y-4 pt-8">
          <div className="max-w-2xl space-y-2">
            <h2 id="calculator-heading" className="text-2xl font-semibold sm:text-3xl">
              Price a loan
            </h2>
            <p className="text-muted-foreground">
              The same math that prices real applications in the demo: monthly payment, APR and every installment, as you type.
            </p>
          </div>
          <LoanCalculator />
        </section>
      </main>
      <footer className="border-t">
        <div className="mx-auto max-w-6xl px-4 py-6 text-sm text-muted-foreground sm:px-6">
          Built by Ikechi Ucheagwu · <a className="underline-offset-4 hover:underline" href="https://ikechi.dev">ikechi.dev</a> ·{' '}
          <a className="underline-offset-4 hover:underline" href="mailto:hello@ikechi.dev">hello@ikechi.dev</a>
        </div>
      </footer>
    </div>
  )
}
