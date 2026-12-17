package dev.ikechi.lendflow.auth;

import java.math.BigDecimal;
import java.time.Clock;

import dev.ikechi.lendflow.auth.AccessTokenService.IssuedAccessToken;
import dev.ikechi.lendflow.auth.AuthDtos.RegisterRequest;
import dev.ikechi.lendflow.notify.EmailRecipients;
import dev.ikechi.lendflow.user.Role;
import dev.ikechi.lendflow.user.User;
import dev.ikechi.lendflow.user.UserRepository;
import dev.ikechi.lendflow.web.ApiProblemException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

	static final long MIN_FORM_MILLIS = 2_000;

	private final UserRepository users;

	private final PasswordEncoder passwords;

	private final AccessTokenService accessTokens;

	private final RefreshTokenService refreshTokens;

	private final Clock clock;

	/** Compared against when the email is unknown, so a miss takes as long as a wrong password. */
	private final String timingDummyHash;

	private final EmailRecipients emailRecipients;

	public AuthService(UserRepository users, PasswordEncoder passwords, AccessTokenService accessTokens,
			RefreshTokenService refreshTokens, Clock clock, EmailRecipients emailRecipients) {
		this.emailRecipients = emailRecipients;
		this.users = users;
		this.passwords = passwords;
		this.accessTokens = accessTokens;
		this.refreshTokens = refreshTokens;
		this.clock = clock;
		this.timingDummyHash = passwords.encode("timing-dummy-password");
	}

	/** Open borrower sign-up. Bots that fill the honeypot or submit in under 2 seconds are turned away. */
	@Transactional
	public Session register(RegisterRequest request) {
		boolean honeypotFilled = request.website() != null && !request.website().isBlank();
		boolean tooFast = request.formElapsedMs() == null || request.formElapsedMs() < MIN_FORM_MILLIS;
		if (honeypotFilled || tooFast) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Sign-up rejected",
					"Sign-up could not be completed. Please try again.");
		}
		String email = User.normalizeEmail(request.email());
		if (users.existsByEmail(email)) {
			throw emailTaken();
		}
		User user;
		try {
			user = users.saveAndFlush(new User(email, passwords.encode(request.password()), request.fullName().trim(),
					Role.BORROWER, BigDecimal.ZERO, clock.instant()));
		}
		catch (DataIntegrityViolationException raceOnUniqueEmail) {
			throw emailTaken();
		}
		emailRecipients.startAccount(user);
		return startSession(user);
	}

	@Transactional
	public Session login(String email, String password) {
		User user = users.findByEmail(User.normalizeEmail(email)).orElse(null);
		String hash = (user != null && user.getPasswordHash() != null) ? user.getPasswordHash() : timingDummyHash;
		boolean matches = passwords.matches(password, hash);
		if (user == null || user.getPasswordHash() == null || !matches) {
			throw new ApiProblemException(HttpStatus.UNAUTHORIZED, "Sign-in failed", "Email or password is incorrect.");
		}
		return startSession(user);
	}

	/** Signs in as an existing user without a password. Only the demo profile calls this. */
	@Transactional
	public Session loginAs(User user) {
		return startSession(user);
	}

	/** The account behind a valid token. 401 when it has been deleted since, e.g. by a demo reset. */
	@Transactional(readOnly = true)
	public User signedIn(long userId) {
		return users.findById(userId)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
	}

	@Transactional(noRollbackFor = RefreshTokenService.InvalidRefreshTokenException.class)
	public Session refresh(String refreshToken) {
		RefreshTokenService.Rotation rotation = refreshTokens.rotate(refreshToken);
		return new Session(rotation.user(), accessTokens.issue(rotation.user()), rotation.refreshToken());
	}

	@Transactional
	public void logout(String refreshToken) {
		refreshTokens.revokeFamilyOf(refreshToken);
	}

	private Session startSession(User user) {
		return new Session(user, accessTokens.issue(user), refreshTokens.startFamily(user));
	}

	private static ApiProblemException emailTaken() {
		return new ApiProblemException(HttpStatus.CONFLICT, "Email already registered",
				"An account with this email already exists.");
	}

	public record Session(User user, IssuedAccessToken accessToken, String refreshToken) {
	}

}
