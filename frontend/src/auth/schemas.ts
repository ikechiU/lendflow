import { z } from 'zod'

/** Mirrors the backend's validation so most mistakes are caught before a request is sent. */

export const loginSchema = z.object({
  email: z.email('Enter a valid email address.'),
  password: z.string().min(1, 'Enter your password.'),
})

export const registerSchema = z.object({
  fullName: z.string().trim().min(1, 'Enter your name.').max(120, 'Use 120 characters or fewer.'),
  email: z.email('Enter a valid email address.').max(254),
  password: z
    .string()
    .min(10, 'Use at least 10 characters.')
    .max(72, 'Use 72 characters or fewer.'),
  /** Honeypot: hidden from people, so only bots fill it in. */
  website: z.string().max(0).optional().default(''),
})

export type LoginForm = z.infer<typeof loginSchema>
export type RegisterForm = z.input<typeof registerSchema>
