package dev.ikechi.lendflow.dashboard;

import dev.ikechi.lendflow.dashboard.DashboardDtos.Dashboard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Dashboard")
public class DashboardController {

	private final DashboardService dashboards;

	public DashboardController(DashboardService dashboards) {
		this.dashboards = dashboards;
	}

	@GetMapping("/api/v1/dashboard")
	@PreAuthorize("hasAnyRole('LOAN_OFFICER', 'ADMIN')")
	@Operation(summary = "Portfolio at risk, aging and collections as of the business date",
			security = @SecurityRequirement(name = "bearer"))
	public Dashboard dashboard() {
		return dashboards.dashboard();
	}

}
