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
