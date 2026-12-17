package dev.ikechi.lendflow.bureau;

import java.time.LocalDate;

import dev.ikechi.lendflow.domain.credit.CreditReport;

/**
 * A credit bureau. The demo uses {@link MockCreditBureau}; a real one (Equifax or TransUnion style)
 * would be another implementation behind the same method, called outside any database transaction.
 */
public interface CreditBureauClient {

	/** Who to look up. A real bureau also needs an address, a date of birth and recorded consent. */
	record Inquiry(String fullName, String email, LocalDate asOf) {
	}

	/**
	 * Fetches a report. No file is a normal answer: a report without a score or accounts.
	 *
	 * @throws CreditBureauUnavailableException when the bureau cannot answer now; trying again is safe
	 */
	CreditReport pull(Inquiry inquiry);

	class CreditBureauUnavailableException extends RuntimeException {

		public CreditBureauUnavailableException(String message, Throwable cause) {
			super(message, cause);
		}

	}

}
