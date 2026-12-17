package dev.ikechi.lendflow.domain.credit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * One account on a credit report.
 *
 * @param limit          the credit limit of a card, or the original amount of a loan
 * @param monthlyPayment the payment the lender reports; zero for closed accounts
 * @param latePayments   payments 30 or more days late in the last 24 months
 */
public record Tradeline(Kind kind, Status status, String lender, LocalDate openedOn, BigDecimal limit,
		BigDecimal balance, BigDecimal monthlyPayment, int latePayments) {

	public enum Kind {

		CREDIT_CARD, AUTO, STUDENT, PERSONAL, MORTGAGE

	}

	public enum Status {

		OPEN, CLOSED, IN_COLLECTION

	}

	public Tradeline {
		Objects.requireNonNull(kind, "kind is required");
		Objects.requireNonNull(status, "status is required");
		Objects.requireNonNull(lender, "lender is required");
		Objects.requireNonNull(openedOn, "opened date is required");
		if (limit.signum() < 0 || balance.signum() < 0 || monthlyPayment.signum() < 0 || latePayments < 0) {
			throw new IllegalArgumentException("tradeline figures must not be negative");
		}
	}

}
