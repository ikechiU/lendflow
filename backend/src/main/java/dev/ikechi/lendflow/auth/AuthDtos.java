package dev.ikechi.lendflow.auth;

import java.math.BigDecimal;

import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request and response bodies for /api/v1/auth and /api/v1/me. */
public final class AuthDtos {

	private AuthDtos() {
	}

	public record RegisterRequest(
			@Schema(example = "jamie@example.org") @NotBlank @Email @Size(max = 254) String email,
			@Schema(description = "At least 10 characters") @NotBlank @Size(min = 10, max = 72) String password,
			@Schema(example = "Jamie Rivera") @NotBlank @Size(max = 120) String fullName,
			@Schema(description = "Honeypot: hidden in the form and must stay empty") String website,
			@Schema(description = "Milliseconds the visitor spent on the form; under 2000 is rejected as a bot",
					example = "8000") Long formElapsedMs) {
	}

	public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
	}

	public record DemoLoginRequest(@Schema(example = "LOAN_OFFICER") @NotNull Role role) {
	}

	/**
	 * Returned by every successful sign-in or refresh. The refresh token is not in the body: it is set
	 * as an HttpOnly cookie scoped to /api/v1/auth.
	 */
	public record AuthResponse(String accessToken, String tokenType, long expiresIn, MeResponse user) {
	}

	public record MeResponse(long id, String email, String fullName, Role role, BigDecimal approvalLimit,
			@Schema(description = "True for the three one-click demo accounts, which can switch role") boolean demo) {

		public static MeResponse of(User user) {
			return new MeResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
					user.getApprovalLimit(), DemoAccounts.isDemo(user));
		}

	}

}
