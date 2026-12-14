package dev.ikechi.lendflow.demo;

import dev.ikechi.lendflow.auth.AuthController;
import dev.ikechi.lendflow.auth.AuthDtos.AuthResponse;
import dev.ikechi.lendflow.auth.AuthService;
import dev.ikechi.lendflow.auth.DemoAccounts;
import dev.ikechi.lendflow.demo.DemoDtos.ClockView;
import dev.ikechi.lendflow.demo.DemoDtos.TravelRequest;
import dev.ikechi.lendflow.demo.DemoDtos.TravelResult;
import dev.ikechi.lendflow.user.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The demo's business date, time machine and reset. Not mapped outside the demo profile. */
@RestController
@Profile("demo")
@Tag(name = "Demo")
@SecurityRequirement(name = "bearer")
public class DemoController {

	private final DemoService demo;

	private final AuthService auth;

	private final AuthController authController;

	private final UserRepository users;

	public DemoController(DemoService demo, AuthService auth, AuthController authController, UserRepository users) {
		this.demo = demo;
		this.auth = auth;
		this.authController = authController;
		this.users = users;
	}

	@GetMapping("/api/v1/demo/clock")
	@Operation(summary = "Today's business date, how far the time machine has moved it, and the next reset")
	public ClockView clock() {
		return demo.clock();
	}

	@PostMapping("/api/v1/demo/time-machine")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Move the business date forward 1 to 90 days, then run servicing for the new date (admin)")
	public TravelResult travel(@Valid @RequestBody TravelRequest request, Authentication authentication) {
		return demo.travel(request.days(), Long.parseLong(authentication.getName()));
	}

	@PostMapping("/api/v1/demo/reset")
	@PreAuthorize("hasRole('ADMIN')")
	@Operation(summary = "Return to today: wipe and reseed the demo (admin). Signs the caller in as the new demo admin;"
			+ " everyone else sees the \"demo was reset\" screen")
	public ResponseEntity<AuthResponse> reset() {
		demo.reset(DemoService.ResetReason.RETURN_TO_TODAY);
		return authController.respond(HttpStatus.OK,
				auth.loginAs(users.findByEmail(DemoAccounts.ADMIN).orElseThrow()));
	}

}
