package dev.ikechi.lendflow.auth.demo;

import dev.ikechi.lendflow.auth.AuthController;
import dev.ikechi.lendflow.auth.AuthDtos.AuthResponse;
import dev.ikechi.lendflow.auth.AuthDtos.DemoLoginRequest;
import dev.ikechi.lendflow.auth.AuthService;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * One-click demo logins, also used by the role switcher. Exists only when the demo profile is active:
 * without it this endpoint is not mapped at all.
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
		String email = DemoUsers.accountFor(request.role()).email();
		User user = users.findByEmail(email).orElseGet(() -> {
			// A demo reset may have just wiped the table; recreate the accounts and carry on.
			demoUsers.ensureAccounts();
			return users.findByEmail(email).orElseThrow();
		});
		return authController.respond(HttpStatus.OK, auth.loginAs(user));
	}

}
