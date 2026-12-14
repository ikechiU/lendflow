import { useEffect, useRef } from 'react'
import { useForm } from 'react-hook-form'
import { zodResolver } from '@hookform/resolvers/zod'
import { Link, Navigate, useNavigate } from 'react-router'
import { applyProblem } from '@/auth/applyProblem'
import { registerSchema, type RegisterForm } from '@/auth/schemas'
import { register as registerBorrower } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { DemoNotice } from '@/components/DemoNotice'
import { SessionLoading } from '@/components/SessionLoading'
import { FormField } from '@/components/FormField'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { AuthLayout } from './AuthLayout'

export function RegisterPage() {
  const session = useSession()
  const navigate = useNavigate()
  // Time on the form, sent to the backend: submissions under 2 seconds are treated as bots.
  const openedAt = useRef<number | null>(null)
  useEffect(() => {
    openedAt.current = performance.now()
  }, [])
  const form = useForm<RegisterForm>({
    resolver: zodResolver(registerSchema),
    defaultValues: { fullName: '', email: '', password: '', website: '' },
  })
  const { errors, isSubmitting } = form.formState

  if (session.status === 'signedIn') {
    return <Navigate to="/app" replace />
  }
  // Until the refresh cookie has been checked we don't know if this visitor is already signed in.
  if (session.status === 'loading') {
    return <SessionLoading />
  }

  async function onSubmit(values: RegisterForm) {
    try {
      await registerBorrower({
        fullName: values.fullName,
        email: values.email,
        password: values.password,
        website: values.website ?? '',
        formElapsedMs: Math.round(performance.now() - (openedAt.current ?? performance.now())),
      })
      navigate('/app', { replace: true })
    } catch (error) {
      applyProblem(error, form.setError, ['fullName', 'email', 'password'])
    }
  }

  return (
    <AuthLayout title="Create a borrower account" subtitle="Or skip this and use a demo login.">
      <DemoNotice />
      <form noValidate onSubmit={(event) => void form.handleSubmit(onSubmit)(event)} className="space-y-4">
        <FormField label="Full name" autoComplete="name" error={errors.fullName?.message} {...form.register('fullName')} />
        <FormField label="Email" type="email" autoComplete="email" error={errors.email?.message} {...form.register('email')} />
        <FormField
          label="Password"
          type="password"
          autoComplete="new-password"
          hint="At least 10 characters."
          error={errors.password?.message}
          {...form.register('password')}
        />
        {/* Honeypot: off-screen and skipped by keyboard and screen readers, so only bots fill it. */}
        <div aria-hidden="true" className="absolute -left-[9999px] h-px w-px overflow-hidden">
          <label>
            Website
            <input type="text" tabIndex={-1} autoComplete="off" {...form.register('website')} />
          </label>
        </div>
        {errors.root && <Alert tone="error">{errors.root.message}</Alert>}
        <Button type="submit" className="w-full" disabled={isSubmitting}>
          {isSubmitting ? 'Creating account…' : 'Create account'}
        </Button>
      </form>
      <p className="text-center text-sm text-muted-foreground">
        Already have an account?{' '}
        <Link to="/login" className="font-medium text-brand underline-offset-4 hover:underline">
          Sign in
        </Link>
      </p>
    </AuthLayout>
  )
}
