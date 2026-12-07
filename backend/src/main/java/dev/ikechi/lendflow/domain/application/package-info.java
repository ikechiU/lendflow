/**
 * Loan application rules: the status machine and the maker-checker policy.
 *
 * <p>Plain Java like {@code domain.finance}: no Spring, JPA or system clock, so every legal and
 * illegal transition and every approval rule is tested in isolation.
 */
package dev.ikechi.lendflow.domain.application;
