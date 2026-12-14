package dev.ikechi.lendflow.servicing;

import java.util.List;

import dev.ikechi.lendflow.servicing.ServicingDtos.RunView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Servicing")
@SecurityRequirement(name = "bearer")
public class ServicingController {

	private final ServicingService service;

	public ServicingController(ServicingService service) {
		this.service = service;
	}

	@GetMapping("/api/v1/servicing/runs")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "The last 10 runs of the daily servicing job, newest first (officer, admin)")
	public List<RunView> recent() {
		return service.recent();
	}

	@PostMapping("/api/v1/servicing/runs")
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Run the servicing job now for today's business date: overdue flags and late fees (admin). Safe to repeat")
	public RunView runNow(Authentication authentication) {
		return service.runNow(Long.parseLong(authentication.getName()));
	}

}
