package dev.ikechi.lendflow.application;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import dev.ikechi.lendflow.application.ApplicationDtos.ApplicationDetail;
import dev.ikechi.lendflow.application.ApplicationDtos.ApplicationSummary;
import dev.ikechi.lendflow.application.ApplicationDtos.DecisionRequest;
import dev.ikechi.lendflow.application.ApplicationDtos.DeclineRequest;
import dev.ikechi.lendflow.application.ApplicationDtos.DraftRequest;
import dev.ikechi.lendflow.application.ApplicationDtos.PageResponse;
import dev.ikechi.lendflow.application.ApplicationDtos.StatusCount;
import dev.ikechi.lendflow.domain.application.ApplicationStatus;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/applications")
@Tag(name = "Applications")
@SecurityRequirement(name = "bearer")
public class ApplicationController {

	private final ApplicationService service;

	private final CreditCheckService creditChecks;

	public ApplicationController(ApplicationService service, CreditCheckService creditChecks) {
		this.service = service;
		this.creditChecks = creditChecks;
	}

	private static long userId(Authentication authentication) {
		return Long.parseLong(authentication.getName());
	}

	@GetMapping
	@Operation(summary = "Applications: a borrower's own, or the queue for officers and admins (no drafts). q matches the borrower's name")
	public PageResponse<ApplicationSummary> list(@RequestParam(required = false) List<ApplicationStatus> status,
			@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, Authentication authentication) {
		Set<ApplicationStatus> statuses = (status == null || status.isEmpty())
				? EnumSet.noneOf(ApplicationStatus.class) : EnumSet.copyOf(status);
		return service.list(userId(authentication), statuses, q, page, size);
	}

	@GetMapping("/counts")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Number of applications per status, for the queue tabs (officer, admin)")
	public List<StatusCount> counts() {
		return service.counts();
	}

	@GetMapping("/{id}")
	@Operation(summary = "Detail with schedule, DTI breakdown, approvals and timeline (owner, officer, admin)")
	public ApplicationDetail get(@PathVariable long id, Authentication authentication) {
		return service.get(userId(authentication), id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('BORROWER')")
	@Operation(summary = "Start a draft application (borrower)")
	public ApplicationDetail create(@Valid @RequestBody DraftRequest request, Authentication authentication) {
		return service.create(userId(authentication), request);
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasRole('BORROWER')")
	@Operation(summary = "Save a draft (borrower, owner). Replaces every draft field.")
	public ApplicationDetail update(@PathVariable long id, @Valid @RequestBody DraftRequest request,
			Authentication authentication) {
		return service.updateDraft(userId(authentication), id, request);
	}

	@PostMapping("/{id}/submit")
	@PreAuthorize("hasRole('BORROWER')")
	@Operation(summary = "Submit a complete draft; prices it and snapshots the product terms (borrower, owner)")
	public ApplicationDetail submit(@PathVariable long id, Authentication authentication) {
		return service.submit(userId(authentication), id);
	}

	@PostMapping("/{id}/withdraw")
	@PreAuthorize("hasRole('BORROWER')")
	@Operation(summary = "Withdraw a draft or an undecided application (borrower, owner)")
	public ApplicationDetail withdraw(@PathVariable long id, Authentication authentication) {
		return service.withdraw(userId(authentication), id);
	}

	@PostMapping("/{id}/credit-check")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Fetch a credit report from the mock bureau (officer, admin). 201 with a new report; "
			+ "200 when the last one is still valid, for 30 days")
	public ResponseEntity<ApplicationDetail> creditCheck(@PathVariable long id, Authentication authentication) {
		CreditCheckService.Result result = creditChecks.run(userId(authentication), id);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.application());
	}

	@PostMapping("/{id}/approve")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Approve. Returns APPROVED, or PENDING_SECOND_APPROVAL above the approver's limit")
	public ApplicationDetail approve(@PathVariable long id, @Valid @RequestBody(required = false) DecisionRequest request,
			Authentication authentication) {
		return service.approve(userId(authentication), id, (request == null) ? null : request.note());
	}

	@PostMapping("/{id}/decline")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Decline with a note (officer, admin)")
	public ApplicationDetail decline(@PathVariable long id, @Valid @RequestBody DeclineRequest request,
			Authentication authentication) {
		return service.decline(userId(authentication), id, request.note());
	}

}
