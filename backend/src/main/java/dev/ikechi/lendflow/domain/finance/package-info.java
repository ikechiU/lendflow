/**
 * Pure loan math: schedules, due dates, fees, APR and cost of borrowing.
 *
 * <p>Rules this package follows (summed up in docs/LendFlow-Overview.pdf):
 * <ul>
 *   <li>No Spring, JPA or database code. Everything here is plain Java and is tested in isolation.</li>
 *   <li>Intermediate values use {@link java.math.BigDecimal} with {@link java.math.MathContext#DECIMAL128}.
 *       Money is rounded to cents with {@code HALF_UP} only when a value is stored or shown.</li>
 *   <li>Rates are decimal fractions: 12% is {@code 0.12}. The API layer converts from percent.</li>
 *   <li>Rates are simple periodic: annual ÷ 12 (monthly) or ÷ 52 (weekly), not actual/365.</li>
 *   <li>Dates never come from the system clock; callers pass a date read from a {@link BusinessClock}.</li>
 * </ul>
 */
package dev.ikechi.lendflow.domain.finance;
