package dev.ikechi.lendflow.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.ikechi.lendflow.dashboard.Portfolio.Aging;
import dev.ikechi.lendflow.dashboard.Portfolio.OpenLoan;
import dev.ikechi.lendflow.dashboard.Portfolio.Par;
import io.swagger.v3.oas.annotations.media.Schema;

public final class DashboardDtos {

	private DashboardDtos() {
	}

	public record Summary(@Schema(description = "Active loans") int activeLoans,
			@Schema(description = "Principal still owed on active loans") BigDecimal outstandingPrincipal,
			@Schema(description = "Unpaid principal, interest and fees on installments due before today") BigDecimal pastDue,
			@Schema(description = "Principal disbursed so far in the business month") BigDecimal disbursedThisMonth,
			@Schema(description = "Loans disbursed so far in the business month") int loansDisbursedThisMonth) {
	}

	@Schema(description = "One business month: what fell due and what was collected")
	public record CollectionMonth(@Schema(example = "2027-01") String month,
			@Schema(description = "Installment amounts (with late fees) that fell due in the month, up to today") BigDecimal due,
			@Schema(description = "Repayments received in the month, including payments made early") BigDecimal collected) {
	}

	public record Dashboard(@Schema(description = "The business date everything is measured on") LocalDate asOf,
			Summary summary, List<Par> par, List<Aging> aging, List<CollectionMonth> collections,
			@Schema(description = "The five loans furthest behind") List<OpenLoan> mostOverdue) {
	}

}
