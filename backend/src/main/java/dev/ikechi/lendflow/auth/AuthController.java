package dev.ikechi.lendflow.auth;

import dev.ikechi.lendflow.auth.AuthDtos.AuthResponse;
import dev.ikechi.lendflow.auth.AuthDtos.LoginRequest;
import dev.ikechi.lendflow.auth.AuthDtos.MeResponse;
import dev.ikechi.lendflow.auth.AuthDtos.RegisterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
public class AuthController {

	private final AuthService auth;

	private final RefreshCookie cookie;

	public AuthController(AuthService auth, RefreshCookie cookie) {
		this.auth = auth;
		this.cookie = cookie;
	}

	@PostMapping("/register")
	@Operation(summary = "Borrower sign-up (5 per hour per IP). Signs the new borrower in.")
	public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
		return respond(HttpStatus.CREATED, auth.register(request));
	}

	@PostMapping("/login")
	@Operation(summary = "Sign in with email and password (10 per minute per IP)")
	public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
		return respond(HttpStatus.OK, auth.login(request.email(), request.password()));
	}

	@PostMapping("/refresh")
	@Operation(summary = "Exchange the refresh cookie for a new access token; the cookie is rotated")
	public ResponseEntity<?> refresh(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
		if (token == null || token.isBlank()) {
			return unauthorized("No refresh token.");
		}
		try {
			return respond(HttpStatus.OK, auth.refresh(token));
		}
		catch (RefreshTokenService.InvalidRefreshTokenException ex) {
			return unauthorized("Session expired. Please sign in again.");
		}
	}

	@PostMapping("/logout")
	@Operation(summary = "Revoke the refresh-token family and clear the cookie")
	public ResponseEntity<Void> logout(@CookieValue(name = RefreshCookie.NAME, required = false) String token) {
		if (token != null && !token.isBlank()) {
			auth.logout(token);
		}
		return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear().toString()).build();
	}

	public ResponseEntity<AuthResponse> respond(HttpStatus status, AuthService.Session session) {
		AuthResponse body = new AuthResponse(session.accessToken().value(), "Bearer",
				session.accessToken().lifetimeSeconds(),
				MeResponse.of(session.user()));
		return ResponseEntity.status(status)
			.header(HttpHeaders.SET_COOKIE, cookie.issue(session.refreshToken()).toString())
			.header(HttpHeaders.CACHE_CONTROL, "no-store")
			.body(body);
	}

	private ResponseEntity<ProblemDetail> unauthorized(String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detail);
		problem.setTitle("Not signed in");
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
			.header(HttpHeaders.SET_COOKIE, cookie.clear().toString())
			.body(problem);
	}

}
