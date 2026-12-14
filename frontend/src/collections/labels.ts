import type { Bucket, CollectionOutcome, PromiseToPay } from '@/api/types'

export const OUTCOME_LABELS: Record<CollectionOutcome, string> = {
  NO_ANSWER: 'No answer',
  LEFT_MESSAGE: 'Left a message',
  SPOKE: 'Spoke with borrower',
  PROMISE_TO_PAY: 'Promise to pay',
  DISPUTE: 'Disputes the debt',
}

export const BUCKET_LABELS: Record<Bucket, string> = {
  CURRENT: 'Current',
  D1_30: '1–30 days',
  D31_60: '31–60 days',
  D61_90: '61–90 days',
  D90_PLUS: '90+ days',
}

export const PROMISE_LABELS: Record<PromiseToPay['status'], string> = {
  PENDING: 'Promised',
  KEPT: 'Kept',
  BROKEN: 'Broken',
}
