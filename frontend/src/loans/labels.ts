import type { ApplicationStatus, EmploymentStatus } from '@/api/types'

export const STATUS_LABELS: Record<ApplicationStatus, string> = {
  DRAFT: 'Draft',
  SUBMITTED: 'Submitted',
  PENDING_SECOND_APPROVAL: 'Pending second approval',
  APPROVED: 'Approved',
  DECLINED: 'Declined',
  WITHDRAWN: 'Withdrawn',
  DISBURSED: 'Disbursed',
}

export const EMPLOYMENT_LABELS: Record<EmploymentStatus, string> = {
  EMPLOYED: 'Employed',
  SELF_EMPLOYED: 'Self-employed',
  RETIRED: 'Retired',
  STUDENT: 'Student',
  UNEMPLOYED: 'Not employed',
}

export const TIMELINE_LABELS: Record<string, string> = {
  CREATED: 'Draft started',
  SUBMITTED: 'Submitted',
  APPROVED: 'Approved',
  FIRST_APPROVAL: 'First approval',
  SECOND_APPROVAL: 'Second approval',
  DECLINED: 'Declined',
  WITHDRAWN: 'Withdrawn',
  DISBURSED: 'Disbursed',
}

export const METHOD_LABELS = { FLAT: 'Flat rate', REDUCING_BALANCE: 'Reducing balance' } as const

export const LOAN_TIMELINE_LABELS: Record<string, string> = {
  DISBURSED: 'Disbursed',
  REPAYMENT: 'Payment recorded',
  OVERDUE: 'Payment missed',
  LATE_FEE: 'Late fee charged',
  CLOSED: 'Loan closed',
  PAID_OFF: 'Paid off early',
  COLLECTION_NOTE: 'Collections contact',
}

export const INSTALLMENT_LABELS = {
  PAID: 'Paid',
  PARTIAL: 'Part paid',
  OVERDUE: 'Overdue',
  DUE: 'Next due',
  UPCOMING: 'Upcoming',
} as const
