package dev.ikechi.lendflow.servicing;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

public final class ServicingDtos {

	private ServicingDtos() {
	}

	public record RunView(long id,
			@Schema(description = "The business date the run serviced") LocalDate businessDate,
			ServicingRun.Kind kind,
			@Schema(description = "Who started a manual run; null for scheduled runs") String startedBy,
			ServicingRun.Status status, Instant startedAt, Instant finishedAt,
			@Schema(description = "Loans with an unpaid installment past due that the run looked at") int loansChecked,
			@Schema(description = "Installments newly marked overdue") int installmentsOverdue,
			@Schema(description = "Late fees charged") int lateFees, BigDecimal lateFeeTotal,
			@Schema(description = "Loans that failed and will be retried by the next run") int loansFailed) {
	}

}
