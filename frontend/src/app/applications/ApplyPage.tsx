import { useEffect, useId, useRef, useState } from 'react'
import { Check, ChevronLeft, CircleAlert, LoaderCircle } from 'lucide-react'
import { Link, useNavigate, useParams } from 'react-router'
import type { ApplicationDetail, Product } from '@/api/types'
import { ApiError } from '@/auth/session'
import { useSession } from '@/auth/useSession'
import { FormField } from '@/components/FormField'
import { LoadError, LoadingBlock } from '@/components/PageState'
import { Alert } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { Card } from '@/components/ui/card'
import { Label } from '@/components/ui/label'
import { Select } from '@/components/ui/select'
import { Textarea } from '@/components/ui/textarea'
import { Disclosure } from '@/loans/Disclosure'
import { DtiGauge } from '@/loans/DtiGauge'
import { EMPLOYMENT_LABELS, METHOD_LABELS } from '@/loans/labels'
import { ScheduleTable } from '@/loans/ScheduleTable'
import { applications, products as productApi } from '@/loans/api'
import { frequencyWord, installmentWord, money, moneyWhole, percent } from '@/lib/format'
import { cn } from '@/lib/utils'
import {
  EMPTY_DRAFT,
  STEPS,
  fromDetail,
  stepErrors,
  stepOf,
  toRequest,
  type DraftField,
  type DraftValues,
} from './draftForm'

type SaveState = 'idle' | 'saving' | 'saved' | 'error'

const AUTOSAVE_MS = 700

/**
 * Apply in four steps: product → amount and term → income and debts → review. The draft is saved
 * as the borrower types, so the price and the DTI gauge come from the backend (the source of truth)
 * and the application survives a reload.
 */
export function ApplyPage() {
  const { user } = useSession()
  const navigate = useNavigate()
  const params = useParams()
  const [initialId] = useState(() => (params.id ? Number(params.id) : null))

  const [productList, setProductList] = useState<Product[]>()
  const [loadError, setLoadError] = useState<unknown>(null)
  const [values, setValues] = useState<DraftValues>(EMPTY_DRAFT)
  const [detail, setDetail] = useState<ApplicationDetail | null>(null)
  const [step, setStep] = useState(0)
  const [errors, setErrors] = useState<Partial<Record<DraftField, string>>>({})
  const [formError, setFormError] = useState<string | null>(null)
  const [saveState, setSaveState] = useState<SaveState>('idle')
  const [submitting, setSubmitting] = useState(false)

  const idRef = useRef<number | null>(initialId)
  const chain = useRef<Promise<unknown>>(Promise.resolve())
  const dirty = useRef(false)
  const headingRef = useRef<HTMLHeadingElement>(null)

  // Load products, and the draft when resuming one.
  useEffect(() => {
    let current = true
    Promise.all([productApi.list(), initialId ? applications.get(initialId) : Promise.resolve(null)])
      .then(([list, existing]) => {
        if (!current) return
        if (existing && existing.status !== 'DRAFT') {
          navigate(`/app/applications/${existing.id}`, { replace: true })
          return
        }
        setProductList(list)
        if (existing) {
          setDetail(existing)
          setValues(fromDetail(existing))
          const firstMissing = existing.missingFields.length ? stepOf(existing.missingFields[0]) : STEPS.length - 1
          setStep(firstMissing)
        }
      })
      .catch((e: unknown) => current && setLoadError(e))
    return () => {
      current = false
    }
  }, [initialId, navigate])

  /** Queues a save of the current values behind any save in flight; resolves with the saved detail. */
  function save(next: DraftValues): Promise<ApplicationDetail | null> {
    const body = toRequest(next)
    if (!body) return Promise.resolve(null)
    dirty.current = false
    setSaveState('saving')
    const run = chain.current.then(async () => {
      const id = idRef.current
      const saved = id == null ? await applications.create(body) : await applications.save(id, body)
      if (id == null) {
        idRef.current = saved.id
        navigate(`/app/apply/${saved.id}`, { replace: true })
      }
      setDetail(saved)
      setSaveState(dirty.current ? 'saving' : 'saved')
      return saved
    })
    chain.current = run.catch(() => undefined)
    return run.catch((e: unknown) => {
      setSaveState('error')
      throw e
    })
  }

  // Autosave shortly after typing stops.
  useEffect(() => {
    if (!dirty.current) return
    const timer = setTimeout(() => {
      save(values).catch(() => undefined)
    }, AUTOSAVE_MS)
    return () => clearTimeout(timer)
    // eslint-disable-next-line react-hooks/exhaustive-deps -- save reads refs; re-arming on values is the point
  }, [values])

  function update<K extends keyof DraftValues>(field: K, value: DraftValues[K]) {
    dirty.current = true
    setValues((v) => ({ ...v, [field]: value }))
    setErrors((e) => ({ ...e, [field]: undefined }))
  }

  const product = productList?.find((p) => p.id === values.productId)

  function goTo(target: number) {
    setStep(target)
    setFormError(null)
    requestAnimationFrame(() => headingRef.current?.focus())
  }

  async function next() {
    const found = stepErrors(step, values, product)
    if (Object.keys(found).length) {
      setErrors(found)
      return
    }
    try {
      await save(values)
      goTo(step + 1)
    } catch (e) {
      showServerError(e)
    }
  }

  function showServerError(e: unknown) {
    if (e instanceof ApiError && e.problem.errors && Object.keys(e.problem.errors).length) {
      const fieldErrors = e.problem.errors
      setErrors(fieldErrors as Partial<Record<DraftField, string>>)
      setStep(Math.min(...Object.keys(fieldErrors).map(stepOf)))
      setFormError('Some answers need another look.')
    } else {
      setFormError(e instanceof ApiError ? e.message : 'Couldn’t save. Check your connection and try again.')
    }
  }

  async function submit() {
    if (idRef.current == null) return
    setSubmitting(true)
    setFormError(null)
    try {
      await chain.current
      const submitted = await applications.submit(idRef.current)
      navigate(`/app/applications/${submitted.id}`, { replace: true, state: { justSubmitted: true } })
    } catch (e) {
      showServerError(e)
      setSubmitting(false)
    }
  }

  if (user?.role !== 'BORROWER') {
    return <Alert tone="info">Applying is for borrowers. Switch to the Borrower role in the demo banner to try it.</Alert>
  }
  if (loadError) return <LoadError error={loadError} />
  if (!productList) return <LoadingBlock rows={4} label="Loading products" />

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div className="flex items-center justify-between gap-4">
        <Link to="/app/applications" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
          <ChevronLeft className="size-4" aria-hidden="true" /> My applications
        </Link>
        <SaveIndicator state={saveState} />
      </div>
      <header className="space-y-1">
        <h1 ref={headingRef} tabIndex={-1} className="text-3xl font-semibold outline-none">
          {STEPS[step].title}
        </h1>
        <p className="text-sm text-muted-foreground">
          Step {step + 1} of {STEPS.length}. Your answers are saved as you go.
        </p>
      </header>

      <StepNav step={step} reachable={(i) => i <= step || (detail != null && i <= reachableStep(detail))} onGo={goTo} />

      {formError && (
        <Alert tone="error" className="flex items-start gap-2">
          <CircleAlert className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          {formError}
        </Alert>
      )}

      <form
        noValidate
        onSubmit={(event) => {
          event.preventDefault()
          if (step === STEPS.length - 1) void submit()
          else void next()
        }}
        className="space-y-6"
      >
        {step === 0 && (
          <ProductStep products={productList} selected={values.productId} error={errors.productId} onSelect={(id) => update('productId', id)} />
        )}
        {step === 1 && product && <AmountStep product={product} values={values} errors={errors} detail={detail} update={update} />}
        {step === 2 && <IncomeStep values={values} errors={errors} detail={detail} update={update} />}
        {step === 3 && detail && product && <ReviewStep detail={detail} product={product} onEdit={goTo} />}

        <div className="flex flex-col-reverse gap-3 border-t pt-5 sm:flex-row sm:justify-between">
          <Button type="button" variant="ghost" disabled={step === 0} onClick={() => goTo(step - 1)}>
            Back
          </Button>
          {step < STEPS.length - 1 ? (
            <Button type="submit" disabled={saveState === 'saving' && step === 0}>
              Continue
            </Button>
          ) : (
            <Button type="submit" variant="brand" size="lg" disabled={submitting || !detail?.actions.canSubmit}>
              {submitting && <LoaderCircle className="animate-spin" aria-hidden="true" />}
              Submit application
            </Button>
          )}
        </div>
      </form>
    </div>
  )
}

function reachableStep(detail: ApplicationDetail) {
  return detail.missingFields.length ? Math.min(...detail.missingFields.map(stepOf)) : STEPS.length - 1
}

function SaveIndicator({ state }: { state: SaveState }) {
  const text = { idle: '', saving: 'Saving…', saved: 'Draft saved', error: 'Not saved' }[state]
  return (
    <p role="status" className={cn('flex items-center gap-1 text-xs', state === 'error' ? 'text-destructive' : 'text-muted-foreground')}>
      {state === 'saved' && <Check className="size-3.5" aria-hidden="true" />}
      {text}
    </p>
  )
}

function StepNav({ step, reachable, onGo }: { step: number; reachable: (i: number) => boolean; onGo: (i: number) => void }) {
  return (
    <ol className="grid grid-cols-4 gap-2" aria-label="Application steps">
      {STEPS.map((s, i) => (
        <li key={s.title}>
          <button
            type="button"
            onClick={() => onGo(i)}
            disabled={!reachable(i) || i === step}
            aria-current={i === step ? 'step' : undefined}
            aria-label={`Step ${i + 1}: ${s.title}`}
            className="group w-full text-left disabled:cursor-default"
          >
            <span className={cn('block h-1.5 rounded-full', i <= step ? 'bg-brand' : 'bg-muted')} />
            <span className={cn('mt-2 hidden text-xs sm:block', i === step ? 'font-medium' : 'text-muted-foreground group-enabled:group-hover:text-foreground')}>
              {i + 1}. {s.title}
            </span>
          </button>
        </li>
      ))}
    </ol>
  )
}

function ProductStep({ products, selected, error, onSelect }: { products: Product[]; selected: number | null; error?: string; onSelect: (id: number) => void }) {
  const errorId = useId()
  return (
    <fieldset className="space-y-3" aria-describedby={error ? errorId : undefined}>
      <legend className="sr-only">Choose a loan product</legend>
      {products.map((p) => (
        <label
          key={p.id}
          className={cn(
            'flex cursor-pointer gap-4 rounded-xl border bg-card p-4 transition-colors has-focus-visible:ring-2 has-focus-visible:ring-ring',
            selected === p.id ? 'border-brand ring-1 ring-brand' : 'hover:border-foreground/30',
          )}
        >
          <input type="radio" name="product" className="mt-1 size-4 accent-[var(--brand)]" checked={selected === p.id} onChange={() => onSelect(p.id)} />
          <span className="flex-1 space-y-1">
            <span className="flex flex-wrap items-baseline justify-between gap-2">
              <span className="font-medium">{p.name}</span>
              <span className="font-mono text-sm">{percent(p.annualRatePercent)} nominal</span>
            </span>
            <span className="block text-sm text-muted-foreground">{p.description}</span>
            <span className="block text-xs text-muted-foreground">
              {moneyWhole(p.minAmount)}–{moneyWhole(p.maxAmount)} · {p.minTerm}–{p.maxTerm} {frequencyWord(p.frequency)} ·{' '}
              {METHOD_LABELS[p.interestMethod]} · {p.fee.value > 0 ? (p.fee.type === 'PERCENT' ? `${percent(p.fee.value)} fee` : `${money(p.fee.value)} fee`) : 'no fee'}
            </span>
          </span>
        </label>
      ))}
      {error && (
        <p id={errorId} className="text-sm text-destructive">
          {error}
        </p>
      )}
    </fieldset>
  )
}

type StepProps = {
  values: DraftValues
  errors: Partial<Record<DraftField, string>>
  detail: ApplicationDetail | null
  update: <K extends keyof DraftValues>(field: K, value: DraftValues[K]) => void
}

function AmountStep({ product, values, errors, detail, update }: StepProps & { product: Product }) {
  const quote = detail?.quote
  const fresh = quote && detail.amount === Number(values.amount.replace(/[$,\s]/g, '')) && detail.termCount === Number(values.termCount)
  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField
          label="Amount"
          inputMode="decimal"
          autoComplete="off"
          value={values.amount}
          onChange={(e) => update('amount', e.target.value)}
          error={errors.amount}
          hint={`${moneyWhole(product.minAmount)} to ${moneyWhole(product.maxAmount)}`}
        />
        <FormField
          label={`Term (${frequencyWord(product.frequency)})`}
          inputMode="numeric"
          autoComplete="off"
          value={values.termCount}
          onChange={(e) => update('termCount', e.target.value)}
          error={errors.termCount}
          hint={`${product.minTerm} to ${product.maxTerm} ${installmentWord(product.frequency)} payments`}
        />
      </div>
      <Card className={cn('p-5 transition-opacity', !fresh && 'opacity-60')} aria-live="polite">
        {quote ? (
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div>
              <p className="text-sm text-muted-foreground">Your {installmentWord(product.frequency)} payment</p>
              <p className="font-mono text-3xl font-semibold">{money(quote.installmentAmount)}</p>
            </div>
            <dl className="grid grid-cols-2 gap-x-6 text-sm">
              <dt className="text-muted-foreground">APR</dt>
              <dd className="text-right font-mono">{percent(quote.aprPercent)}</dd>
              <dt className="text-muted-foreground">You receive</dt>
              <dd className="text-right font-mono">{money(quote.netDisbursed)}</dd>
            </dl>
          </div>
        ) : (
          <p className="text-sm text-muted-foreground">Enter an amount and term to see your payment.</p>
        )}
      </Card>
    </div>
  )
}

function IncomeStep({ values, errors, detail, update }: StepProps) {
  const employmentId = useId()
  return (
    <div className="space-y-6">
      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-1.5">
          <Label htmlFor={employmentId}>Employment</Label>
          <Select
            id={employmentId}
            value={values.employmentStatus}
            aria-invalid={errors.employmentStatus ? true : undefined}
            onChange={(e) => update('employmentStatus', e.target.value as DraftValues['employmentStatus'])}
          >
            <option value="">Choose…</option>
            {Object.entries(EMPLOYMENT_LABELS).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </Select>
          {errors.employmentStatus && <p className="text-sm text-destructive">{errors.employmentStatus}</p>}
        </div>
        <FormField
          label="Gross monthly income"
          inputMode="decimal"
          autoComplete="off"
          value={values.monthlyIncome}
          onChange={(e) => update('monthlyIncome', e.target.value)}
          error={errors.monthlyIncome}
          hint="Before tax"
        />
        <FormField
          label="Other debt payments per month"
          inputMode="decimal"
          autoComplete="off"
          value={values.monthlyDebtPayments}
          onChange={(e) => update('monthlyDebtPayments', e.target.value)}
          error={errors.monthlyDebtPayments}
          hint="Cards, car, student loans. 0 if none."
        />
        <FormField
          label="Rent or mortgage per month"
          inputMode="decimal"
          autoComplete="off"
          value={values.housingPayment}
          onChange={(e) => update('housingPayment', e.target.value)}
          error={errors.housingPayment}
          hint="0 if none"
        />
      </div>
      <PurposeField value={values.purpose} error={errors.purpose} onChange={(v) => update('purpose', v)} />
      {detail?.dti && (
        <Card className="p-5" aria-live="polite">
          <DtiGauge dti={detail.dti} />
        </Card>
      )}
    </div>
  )
}

function PurposeField({ value, error, onChange }: { value: string; error?: string; onChange: (v: string) => void }) {
  const id = useId()
  return (
    <div className="space-y-1.5">
      <Label htmlFor={id}>What is the loan for? (optional)</Label>
      <Textarea id={id} rows={2} maxLength={200} value={value} aria-invalid={error ? true : undefined} onChange={(e) => onChange(e.target.value)} />
      {error && <p className="text-sm text-destructive">{error}</p>}
    </div>
  )
}

function ReviewStep({ detail, product, onEdit }: { detail: ApplicationDetail; product: Product; onEdit: (step: number) => void }) {
  const rows: [string, string, number][] = [
    ['Product', product.name, 0],
    ['Amount', money(detail.amount), 1],
    ['Term', `${detail.termCount} ${installmentWord(product.frequency)} payments`, 1],
    ['Employment', detail.employmentStatus ? EMPLOYMENT_LABELS[detail.employmentStatus] : '—', 2],
    ['Gross monthly income', money(detail.monthlyIncome), 2],
    ['Purpose', detail.purpose ?? '—', 2],
  ]
  return (
    <div className="space-y-6">
      <Card className="p-5">
        <dl className="divide-y text-sm">
          {rows.map(([label, value, step]) => (
            <div key={label} className="flex items-center justify-between gap-4 py-2">
              <dt className="text-muted-foreground">{label}</dt>
              <dd className="flex items-center gap-3 text-right">
                <span>{value}</span>
                <Button type="button" variant="link" size="sm" className="h-auto px-0" onClick={() => onEdit(step)} aria-label={`Edit ${label.toLowerCase()}`}>
                  Edit
                </Button>
              </dd>
            </div>
          ))}
        </dl>
      </Card>
      {detail.quote && (
        <section className="space-y-3" aria-labelledby="disclosure-heading">
          <h2 id="disclosure-heading" className="text-lg font-semibold">
            Cost of borrowing
          </h2>
          <Disclosure quote={detail.quote} method={product.interestMethod} />
        </section>
      )}
      {detail.dti && (
        <Card className="p-5">
          <DtiGauge dti={detail.dti} />
        </Card>
      )}
      {detail.quote && (
        <section className="space-y-3" aria-labelledby="schedule-heading">
          <h2 id="schedule-heading" className="text-lg font-semibold">
            Repayment schedule
          </h2>
          <ScheduleTable quote={detail.quote} />
        </section>
      )}
      <p className="text-xs text-muted-foreground">
        Submitting sends your application to a loan officer. The rate and fee shown are locked in when you submit.
        The officer may run a credit check; in this demo the bureau is a mock and nobody real is contacted.
      </p>
    </div>
  )
}
