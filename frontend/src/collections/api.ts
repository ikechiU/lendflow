import { unwrap } from '@/api/call'
import { api } from '@/api/client'
import type { Bucket, CollectionNote, CollectionNoteRequest, CollectionQueue } from '@/api/types'

export const collections = {
  queue: (bucket?: Bucket) =>
    unwrap<CollectionQueue>(api.GET('/api/v1/collections', { params: { query: { bucket } } })),
  notes: (loanId: number) =>
    unwrap<CollectionNote[]>(api.GET('/api/v1/loans/{id}/collection-notes', { params: { path: { id: loanId } } })),
  add: (loanId: number, body: CollectionNoteRequest) =>
    unwrap<CollectionNote>(api.POST('/api/v1/loans/{id}/collection-notes', { params: { path: { id: loanId } }, body })),
}
