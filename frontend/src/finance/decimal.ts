/**
 * Decimal arithmetic that rounds exactly like Java's `BigDecimal` with `MathContext.DECIMAL128`,
 * which the backend uses for every intermediate value. Ordinary numbers would sometimes land on a
 * different cent. Only what the schedule engine needs is here.
 */
export interface Decimal {
  /** The value is `digits × 10^exponent`. */
  readonly digits: bigint
  readonly exponent: number
}

/** Significant digits kept by DECIMAL128. */
const PRECISION = 34

const powers: bigint[] = [1n]
function tenTo(n: number): bigint {
  for (let i = powers.length; i <= n; i++) powers.push(powers[i - 1] * 10n)
  return powers[n]
}

const abs = (n: bigint) => (n < 0n ? -n : n)
const countDigits = (n: bigint) => abs(n).toString().length

export const ZERO: Decimal = { digits: 0n, exponent: 0 }
export const ONE: Decimal = { digits: 1n, exponent: 0 }

/** From plain decimal text such as "0.125", or a whole number. */
export function decimal(value: string | number): Decimal {
  const match = /^(-?\d+)(?:\.(\d+))?$/.exec(String(value))
  if (!match) throw new Error(`Not a plain decimal: ${value}`)
  const fraction = match[2] ?? ''
  return { digits: BigInt(match[1] + fraction), exponent: -fraction.length }
}

/** Rounds to `precision` significant digits, half to even. `sticky` marks a remainder already cut off. */
function round(digits: bigint, exponent: number, precision: number, sticky = false): Decimal {
  const extra = countDigits(digits) - precision
  if (extra <= 0) return { digits, exponent }
  const unit = tenTo(extra)
  const size = abs(digits)
  let kept = size / unit
  const twice = (size % unit) * 2n
  if (twice > unit || (twice === unit && (sticky || kept % 2n === 1n))) kept += 1n
  // Rounding 99…9 up adds a digit, but it is a zero, so the value still has `precision` digits.
  return { digits: digits < 0n ? -kept : kept, exponent: exponent + extra }
}

export function multiply(a: Decimal, b: Decimal, precision = PRECISION): Decimal {
  return round(a.digits * b.digits, a.exponent + b.exponent, precision)
}

export function divide(a: Decimal, b: Decimal, precision = PRECISION): Decimal {
  if (b.digits === 0n) throw new Error('Division by zero')
  // Enough zeros that the quotient has more digits than needed; `sticky` carries the rest.
  const shift = Math.max(0, precision + 2 + countDigits(b.digits) - countDigits(a.digits))
  const scaled = a.digits * tenTo(shift)
  return round(scaled / b.digits, a.exponent - b.exponent - shift, precision, scaled % b.digits !== 0n)
}

/** Exact unless a precision is given. */
export function add(a: Decimal, b: Decimal, precision = Infinity): Decimal {
  const exponent = Math.min(a.exponent, b.exponent)
  const digits = a.digits * tenTo(a.exponent - exponent) + b.digits * tenTo(b.exponent - exponent)
  return round(digits, exponent, precision)
}

export function negate(a: Decimal): Decimal {
  return { digits: -a.digits, exponent: a.exponent }
}

export function subtract(a: Decimal, b: Decimal, precision = Infinity): Decimal {
  return add(a, negate(b), precision)
}

/** `base^-n` by the same steps as `BigDecimal.pow`: square and multiply with a few guard digits. */
export function powNegative(base: Decimal, n: number): Decimal {
  const working = PRECISION + String(n).length + 1
  let result = ONE
  for (const bit of n.toString(2)) {
    result = multiply(result, result, working)
    if (bit === '1') result = multiply(result, base, working)
  }
  const inverse = divide(ONE, result, working)
  return round(inverse.digits, inverse.exponent, PRECISION)
}

/** The value in units of `10^-scale`, half up, like `setScale(scale, HALF_UP)`: cents for scale 2. */
export function toUnits(a: Decimal, scale: number): bigint {
  const shift = a.exponent + scale
  if (shift >= 0) return a.digits * tenTo(shift)
  const unit = tenTo(-shift)
  const rounded = (abs(a.digits) * 2n + unit) / (unit * 2n)
  return a.digits < 0n ? -rounded : rounded
}

export function fromCents(cents: bigint): Decimal {
  return { digits: cents, exponent: -2 }
}

export function toNumber(a: Decimal): number {
  return Number(`${a.digits}e${a.exponent}`)
}
