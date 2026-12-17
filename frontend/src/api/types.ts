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
export type CreditCheck = Nullable<DeepRequired<Schemas['CreditCheck']>, 'score' | 'cardUtilizationPercent' | 'requestedBy'>
export type CreditBand = CreditCheck['band']
export type Tradeline = CreditCheck['tradelines'][number]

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
    | 'loanId'
  >,
  'actions' | 'approvals' | 'timeline' | 'creditCheck'
> & { actions: Actions; creditCheck: CreditCheck | null; approvals: Approval[]; timeline: TimelineEntry[] }

export type ApplicationSummary = Nullable<
  DeepRequired<Schemas['ApplicationSummary']>,
  'amount' | 'termCount' | 'installmentAmount' | 'dtiPercent' | 'dtiBand' | 'submittedAt'
>
export type ApplicationPage = { items: ApplicationSummary[]; page: number; size: number; totalItems: number; totalPages: number }
export type StatusCount = DeepRequired<Schemas['StatusCount']>
export type DraftRequest = Schemas['DraftRequest']

// ---- loans ---------------------------------------------------------------------------------------

type RequiredLoan = DeepRequired<Schemas['LoanDetail']>
export type LoanStatus = RequiredLoan['status']
export type InstallmentRow = Nullable<RequiredLoan['installments'][number], 'paidOn'>
export type InstallmentView = InstallmentRow['status']
export type RepaymentRow = Nullable<RequiredLoan['repayments'][number], 'note' | 'recordedBy'>
export type LoanTimelineEntry = Nullable<RequiredLoan['timeline'][number], 'fromStatus' | 'toStatus' | 'actorName' | 'note'>
export type LoanDisclosure = RequiredLoan['disclosure']
export type LoanDetail = Omit<Nullable<RequiredLoan, 'closedOn' | 'nextDue'>, 'installments' | 'repayments' | 'timeline'> & {
  installments: InstallmentRow[]
  repayments: RepaymentRow[]
  timeline: LoanTimelineEntry[]
}
export type LoanSummary = Nullable<DeepRequired<Schemas['LoanSummary']>, 'nextDueDate' | 'nextDueAmount'>
export type LoanPage = { items: LoanSummary[]; page: number; size: number; totalItems: number; totalPages: number }
export type RepaymentRequest = Schemas['RepaymentRequest']
export type RepaymentResult = { repayment: RepaymentRow; loan: LoanDetail }
export type ServicingRun = Nullable<DeepRequired<Schemas['RunView']>, 'startedBy' | 'finishedAt'>

export type DemoClock = Nullable<DeepRequired<Schemas['ClockView']>, 'nextResetAt'>
export type TravelResult = { clock: DemoClock; servicing: ServicingRun | null }

export type CheckoutView = DeepRequired<Schemas['CheckoutView']>
export type CheckoutStatus = Nullable<DeepRequired<Schemas['CheckoutStatusView']>, 'problem'>

export type NotificationItem = Nullable<DeepRequired<Schemas['NotificationView']>, 'loanId'>
export type Outbox = { items: NotificationItem[]; unread: number }
export type EmailStatus = Nullable<DeepRequired<Schemas['EmailStatus']>, 'email' | 'confirmationSentAt'>
export type LinkResult = DeepRequired<Schemas['LinkResult']>

export type Dashboard = DeepRequired<Schemas['Dashboard']>

export type PayoffQuote = DeepRequired<Schemas['PayoffQuote']>
export type PayoffRequest = Schemas['PayoffRequest']

export type Bucket = DeepRequired<Schemas['BucketCount']>['bucket']
export type CollectionOutcome = DeepRequired<Schemas['Note']>['outcome']
export type PromiseToPay = DeepRequired<Schemas['Promise']>
export type CollectionNote = Nullable<Omit<DeepRequired<Schemas['Note']>, 'promise'>, 'note' | 'authorName'> & {
  promise: PromiseToPay | null
}
export type CollectionNoteRequest = Schemas['NoteRequest']
export type QueueItem = Nullable<
  Omit<DeepRequired<Schemas['QueueItem']>, 'promise' | 'lastContact'>,
  'lastPaymentOn'
> & {
  promise: PromiseToPay | null
  lastContact: (Nullable<DeepRequired<Schemas['LastContact']>, 'authorName'>) | null
}
export type CollectionQueue = Omit<DeepRequired<Schemas['Queue']>, 'items'> & { items: QueueItem[] }
