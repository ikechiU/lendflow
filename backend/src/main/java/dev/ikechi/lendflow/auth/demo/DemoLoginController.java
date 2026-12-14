package dev.ikechi.lendflow.auth.demo;

import dev.ikechi.lendflow.auth.AuthController;
import dev.ikechi.lendflow.auth.AuthDtos.AuthResponse;
import dev.ikechi.lendflow.auth.AuthDtos.DemoLoginRequest;
import dev.ikechi.lendflow.auth.AuthService;
import dev.ikechi.lendflow.auth.DemoAccounts;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * One-click demo logins and the demo banner's role switcher. Exist only when the demo profile is
 * active: without it neither endpoint is mapped.
 *
 * <p>Switching has its own endpoint so it can have a looser rate limit than signing in: only a
 * signed-in demo account may call it, and it is limited to the three demo accounts.
 */
@RestController
@Profile("demo")
@Tag(name = "Auth")
public class DemoLoginController {

	private final AuthService auth;

	private final AuthController authController;

	private final UserRepository users;

	private final DemoUsers demoUsers;

	public DemoLoginController(AuthService auth, AuthController authController, UserRepository users,
			DemoUsers demoUsers) {
		this.auth = auth;
		this.authController = authController;
		this.users = users;
		this.demoUsers = demoUsers;
	}

	@PostMapping("/api/v1/auth/demo-login")
	@Operation(summary = "Demo only: sign in as the demo Borrower, Loan Officer or Admin. No password.")
	public ResponseEntity<AuthResponse> demoLogin(@Valid @RequestBody DemoLoginRequest request) {
		return authController.respond(HttpStatus.OK, auth.loginAs(demoAccount(request)));
	}

	@PostMapping("/api/v1/demo/switch")
	@Operation(summary = "Demo only: switch a signed-in demo account to another demo role (60 per minute per IP)",
			security = @SecurityRequirement(name = "bearer"))
	public ResponseEntity<AuthResponse> switchRole(@Valid @RequestBody DemoLoginRequest request,
			Authentication authentication) {
		User current = users.findById(Long.parseLong(authentication.getName()))
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
		if (!DemoAccounts.isDemo(current)) {
			throw new ApiProblemException(HttpStatus.FORBIDDEN, "Not a demo account",
					"Only the demo accounts can switch role. Sign out to try the demo.");
		}
		return authController.respond(HttpStatus.OK, auth.loginAs(demoAccount(request)));
	}

	private User demoAccount(DemoLoginRequest request) {
		String email = DemoUsers.accountFor(request.role()).email();
		return users.findByEmail(email).orElseGet(() -> {
			// A demo reset may have just wiped the table; recreate the accounts and carry on.
			demoUsers.ensureAccounts();
			return users.findByEmail(email).orElseThrow();
		});
	}

}
