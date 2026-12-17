package dev.ikechi.lendflow.loan;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import dev.ikechi.lendflow.application.ApplicationDtos.PageResponse;
import dev.ikechi.lendflow.loan.LoanDtos.Disclosure;
import dev.ikechi.lendflow.loan.LoanDtos.LoanDetail;
import dev.ikechi.lendflow.loan.LoanDtos.LoanSummary;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentRequest;
import dev.ikechi.lendflow.loan.LoanDtos.RepaymentResult;
import dev.ikechi.lendflow.web.idempotency.Idempotency;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Loans")
@SecurityRequirement(name = "bearer")
public class LoanController {

	private final LoanService service;

	private final PayoffService payoffs;

	public LoanController(LoanService service, PayoffService payoffs) {
		this.service = service;
		this.payoffs = payoffs;
	}

	private static long userId(Authentication authentication) {
		return Long.parseLong(authentication.getName());
	}

	@PostMapping("/api/v1/applications/{id}/disburse")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Pay out an approved application today; creates the loan and its schedule (officer, admin)")
	public LoanDetail disburse(@PathVariable long id, Authentication authentication) {
		return service.disburse(userId(authentication), id);
	}

	@GetMapping("/api/v1/loans")
	@Operation(summary = "Loans: a borrower's own, or the whole book for officers and admins. minDpd=30 keeps loans 30+ days past due; q matches the borrower's name")
	public PageResponse<LoanSummary> list(@RequestParam(required = false) List<LoanStatus> status,
			@RequestParam(defaultValue = "0") int minDpd, @RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
			Authentication authentication) {
		Set<LoanStatus> statuses = (status == null || status.isEmpty()) ? EnumSet.noneOf(LoanStatus.class)
				: EnumSet.copyOf(status);
		return service.list(userId(authentication), statuses, Math.max(minDpd, 0), q, page, size);
	}

	@GetMapping("/api/v1/loans/{id}")
	@Operation(summary = "Loan detail: schedule with per-installment status, payments with their split, balances (owner, officer, admin)")
	public LoanDetail get(@PathVariable long id, Authentication authentication) {
		return service.get(userId(authentication), id);
	}

	@GetMapping("/api/v1/loans/{id}/disclosure")
	@Operation(summary = "APR, finance charge, fees and total of payments (owner, officer, admin)")
	public Disclosure disclosure(@PathVariable long id, Authentication authentication) {
		return service.disclosure(userId(authentication), id);
	}

	@PostMapping("/api/v1/loans/{id}/repayments")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Record a payment received outside the app (officer, admin). Retries with the same Idempotency-Key return the first result")
	public ResponseEntity<RepaymentResult> recordRepayment(@PathVariable long id,
			@Parameter(description = "A unique value per payment, e.g. a UUID; reuse it when retrying")
			@RequestHeader(name = Idempotency.HEADER, required = false) String idempotencyKey,
			@Valid @RequestBody RepaymentRequest request, Authentication authentication) {
		LoanService.Recorded recorded = service.recordRepayment(userId(authentication), id, request, idempotencyKey);
		return ResponseEntity.status(recorded.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
			.header("Idempotent-Replayed", Boolean.toString(recorded.replayed()))
			.body(recorded.result());
	}

	@GetMapping("/api/v1/loans/{id}/payoff")
	@Operation(summary = "What paying the loan off in full costs today, and the interest that saves (owner, officer, admin)")
	public LoanDtos.PayoffQuote payoff(@PathVariable long id, Authentication authentication) {
		return payoffs.quote(userId(authentication), id);
	}

	@PostMapping("/api/v1/loans/{id}/payoff")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Record a payoff received outside the app and close the loan (officer, admin). The amount must"
			+ " equal today's quote; retries with the same Idempotency-Key return the first result")
	public ResponseEntity<RepaymentResult> recordPayoff(@PathVariable long id,
			@Parameter(description = "A unique value per payoff, e.g. a UUID; reuse it when retrying")
			@RequestHeader(name = Idempotency.HEADER, required = false) String idempotencyKey,
			@Valid @RequestBody LoanDtos.PayoffRequest request, Authentication authentication) {
		LoanService.Recorded recorded = payoffs.recordPayoff(userId(authentication), id, request, idempotencyKey);
		return ResponseEntity.status(recorded.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
			.header("Idempotent-Replayed", Boolean.toString(recorded.replayed()))
			.body(recorded.result());
	}

}
