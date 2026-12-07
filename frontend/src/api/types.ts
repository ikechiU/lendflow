import type { components } from './schema'

/**
 * springdoc marks every response field optional, but the backend always sends them.
 * Response types are therefore made required here, once, instead of `?.` everywhere.
 */
type DeepRequired<T> = T extends object ? { [K in keyof T]-?: DeepRequired<NonNullable<T[K]>> } : T

type Schemas = components['schemas']

export type Me = DeepRequired<Schemas['MeResponse']>
export type AuthResponse = DeepRequired<Schemas['AuthResponse']>
export type Role = Me['role']

export type RegisterRequest = Schemas['RegisterRequest']
export type LoginRequest = Schemas['LoginRequest']

/** RFC 7807 problem body returned by every API error. */
export type Problem = {
  title?: string
  detail?: string
  status?: number
  errors?: Record<string, string>
}

// ---- products and applications -------------------------------------------------------------

/** Makes the listed keys nullable again: the backend sends null for them until they are known. */
type Nullable<T, K extends keyof T> = Omit<T, K> & { [P in K]: T[P] | null }

export type Product = DeepRequired<Schemas['ProductResponse']>
export type ProductRequest = Schemas['ProductRequest']
export type Fee = Product['fee']
export type Frequency = Product['frequency']
export type InterestMethod = Product['interestMethod']

export type Quote = DeepRequired<Schemas['SchedulePreviewResponse']>
export type Installment = Quote['installments'][number]
export type Dti = DeepRequired<Schemas['Dti']>
export type DtiBand = Dti['band']

export type ApplicationStatus = DeepRequired<Schemas['ApplicationDetail']>['status']
export type EmploymentStatus = DeepRequired<Schemas['ApplicationDetail']>['employmentStatus']

type RequiredDetail = DeepRequired<Schemas['ApplicationDetail']>
export type Actions = Nullable<RequiredDetail['actions'], 'approveOutcome' | 'blockedReason'>
export type Approval = Nullable<RequiredDetail['approvals'][number], 'note'>
export type TimelineEntry = Nullable<RequiredDetail['timeline'][number], 'fromStatus' | 'toStatus' | 'actorName' | 'note'>

export type ApplicationDetail = Omit<
  Nullable<
    RequiredDetail,
    | 'amount'
    | 'termCount'
    | 'purpose'
    | 'employmentStatus'
    | 'monthlyIncome'
    | 'monthlyDebtPayments'
    | 'housingPayment'
    | 'quote'
    | 'dti'
    | 'submittedAt'
    | 'decidedAt'
  >,
  'actions' | 'approvals' | 'timeline'
> & { actions: Actions; approvals: Approval[]; timeline: TimelineEntry[] }

export type ApplicationSummary = Nullable<
  DeepRequired<Schemas['ApplicationSummary']>,
  'amount' | 'termCount' | 'installmentAmount' | 'dtiPercent' | 'dtiBand' | 'submittedAt'
>
export type ApplicationPage = { items: ApplicationSummary[]; page: number; size: number; totalItems: number; totalPages: number }
export type StatusCount = DeepRequired<Schemas['StatusCount']>
export type DraftRequest = Schemas['DraftRequest']
