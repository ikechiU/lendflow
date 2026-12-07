import { loginSchema, registerSchema } from './schemas'

describe('loginSchema', () => {
  test('accepts an email and any non-empty password', () => {
    expect(loginSchema.safeParse({ email: 'a@b.co', password: 'x' }).success).toBe(true)
  })

  test('rejects a bad email and an empty password', () => {
    const result = loginSchema.safeParse({ email: 'nope', password: '' })
    expect(result.success).toBe(false)
    const fields = result.error?.issues.map((i) => i.path[0])
    expect(fields).toEqual(expect.arrayContaining(['email', 'password']))
  })
})

describe('registerSchema', () => {
  const valid = { fullName: 'Jamie Rivera', email: 'jamie@example.org', password: 'correct horse' }

  test('accepts a valid sign-up and defaults the honeypot to empty', () => {
    const result = registerSchema.safeParse(valid)
    expect(result.success).toBe(true)
    expect(result.data?.website).toBe('')
  })

  test('matches the backend password rule: 10 to 72 characters', () => {
    expect(registerSchema.safeParse({ ...valid, password: 'x'.repeat(9) }).success).toBe(false)
    expect(registerSchema.safeParse({ ...valid, password: 'x'.repeat(10) }).success).toBe(true)
    expect(registerSchema.safeParse({ ...valid, password: 'x'.repeat(73) }).success).toBe(false)
  })

  test('rejects a blank name after trimming', () => {
    expect(registerSchema.safeParse({ ...valid, fullName: '   ' }).success).toBe(false)
  })

  test('rejects a filled honeypot', () => {
    expect(registerSchema.safeParse({ ...valid, website: 'http://spam.example' }).success).toBe(false)
  })
})
