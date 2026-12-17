import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type {
  ApplicationDetail,
  ApplicationPage,
  ApplicationStatus,
  DraftRequest,
  LoanDetail,
  LoanPage,
  LoanStatus,
  Product,
  ProductRequest,
  RepaymentRequest,
  PayoffQuote,
  PayoffRequest,
  RepaymentResult,
  ServicingRun,
  StatusCount,
  CheckoutStatus,
  CheckoutView,
} from '@/api/types'

export const products = {
  list: (includeInactive = false) =>
    unwrap<Product[]>(api.GET('/api/v1/products', { params: { query: { includeInactive } } })),
  create: (body: ProductRequest) => unwrap<Product>(api.POST('/api/v1/products', { body })),
  update: (id: number, body: ProductRequest) =>
    unwrap<Product>(api.PUT('/api/v1/products/{id}', { params: { path: { id } }, body })),
}

const path = (id: number) => ({ params: { path: { id } } })

export const applications = {
  list: (status: ApplicationStatus[] = [], q = '', page = 0, size = 20) =>
    unwrap<ApplicationPage>(
      api.GET('/api/v1/applications', { params: { query: { status: status.length ? status : undefined, q: q || undefined, page, size } } }),
    ),
  counts: () => unwrap<StatusCount[]>(api.GET('/api/v1/applications/counts')),
  get: (id: number) => unwrap<ApplicationDetail>(api.GET('/api/v1/applications/{id}', path(id))),
  create: (body: DraftRequest) => unwrap<ApplicationDetail>(api.POST('/api/v1/applications', { body })),
  save: (id: number, body: DraftRequest) =>
    unwrap<ApplicationDetail>(api.PUT('/api/v1/applications/{id}', { ...path(id), body })),
  submit: (id: number) => unwrap<ApplicationDetail>(api.POST('/api/v1/applications/{id}/submit', path(id))),
  withdraw: (id: number) => unwrap<ApplicationDetail>(api.POST('/api/v1/applications/{id}/withdraw', path(id))),
  /** Officers and admins. Returns the stored report instead while it is still valid. */
  creditCheck: (id: number) => unwrap<ApplicationDetail>(api.POST('/api/v1/applications/{id}/credit-check', path(id))),
  approve: (id: number, note: string) =>
    unwrap<ApplicationDetail>(api.POST('/api/v1/applications/{id}/approve', { ...path(id), body: { note: note || undefined } })),
  decline: (id: number, note: string) =>
    unwrap<ApplicationDetail>(api.POST('/api/v1/applications/{id}/decline', { ...path(id), body: { note } })),
  disburse: (id: number) => unwrap<LoanDetail>(api.POST('/api/v1/applications/{id}/disburse', path(id))),
}

export const loans = {
  list: (status: LoanStatus[] = [], minDpd = 0, q = '', page = 0, size = 20) =>
    unwrap<LoanPage>(
      api.GET('/api/v1/loans', { params: { query: { status: status.length ? status : undefined, minDpd, q: q || undefined, page, size } } }),
    ),
  get: (id: number) => unwrap<LoanDetail>(api.GET('/api/v1/loans/{id}', path(id))),
  /** `key` must stay the same when the same payment is retried, so it is never recorded twice. */
  recordRepayment: (id: number, body: RepaymentRequest, key: string) =>
    unwrap<RepaymentResult>(
      api.POST('/api/v1/loans/{id}/repayments', { params: { path: { id }, header: { 'Idempotency-Key': key } }, body }),
    ),
  payoff: (id: number) => unwrap<PayoffQuote>(api.GET('/api/v1/loans/{id}/payoff', path(id))),
  /** The amount must equal today's quote; `key` stays the same when the same payoff is retried. */
  recordPayoff: (id: number, body: PayoffRequest, key: string) =>
    unwrap<RepaymentResult>(
      api.POST('/api/v1/loans/{id}/payoff', { params: { path: { id }, header: { 'Idempotency-Key': key } }, body }),
    ),
}

export const cardPayments = {
  /** Opens (or reopens) Stripe Checkout for the next installment, or for today's payoff. */
  start: (loanId: number, purpose: 'INSTALLMENT' | 'PAYOFF' = 'INSTALLMENT') =>
    unwrap<CheckoutView>(
      api.POST('/api/v1/loans/{id}/checkout-session', { params: { path: { id: loanId }, query: { purpose } } }),
    ),
  status: (sessionId: string) =>
    unwrap<CheckoutStatus>(api.GET('/api/v1/checkout-sessions/{sessionId}', { params: { path: { sessionId } } })),
}

export const servicing = {
  recent: () => unwrap<ServicingRun[]>(api.GET('/api/v1/servicing/runs')),
  runNow: () => unwrap<ServicingRun>(api.POST('/api/v1/servicing/runs')),
}
