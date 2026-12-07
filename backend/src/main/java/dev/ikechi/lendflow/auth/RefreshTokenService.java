package dev.ikechi.lendflow.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import dev.ikechi.lendflow.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opaque refresh tokens with rotation and reuse detection.
 *
 * <p>Each login starts a family. A refresh revokes the presented token and issues the next one in the
 * same family. If a token that was already rotated is presented again, someone replayed it, so the
 * whole family is revoked and every device holding it must log in again.
 */
@Service
public class RefreshTokenService {

	private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);

	private static final SecureRandom RANDOM = new SecureRandom();

	private final RefreshTokenRepository tokens;

	private final AuthProperties properties;

	private final Clock clock;

	public RefreshTokenService(RefreshTokenRepository tokens, AuthProperties properties, Clock clock) {
		this.tokens = tokens;
		this.properties = properties;
		this.clock = clock;
	}

	/** Starts a new family for a fresh login. Returns the raw token for the cookie. */
	@Transactional
	public String startFamily(User user) {
		return issue(user, UUID.randomUUID());
	}

	/**
	 * Exchanges a refresh token for the next one in its family.
	 *
	 * @throws InvalidRefreshTokenException if the token is unknown, expired or already used
	 */
	// The family revocation on reuse must be committed even though the call fails.
	@Transactional(noRollbackFor = InvalidRefreshTokenException.class)
	public Rotation rotate(String rawToken) {
		Instant now = clock.instant();
		RefreshToken current = tokens.findForUpdate(hash(rawToken))
			.orElseThrow(() -> new InvalidRefreshTokenException("unknown refresh token"));
		if (current.isRevoked()) {
			int revoked = tokens.revokeFamily(current.getFamilyId(), now);
			log.warn("Refresh token reuse for user {}: revoked {} token(s) in family {}", current.getUser().getId(),
					revoked, current.getFamilyId());
			throw new InvalidRefreshTokenException("refresh token was already used");
		}
		if (current.isExpired(now)) {
			throw new InvalidRefreshTokenException("refresh token expired");
		}
		current.revoke(now);
		User user = current.getUser();
		return new Rotation(user, issue(user, current.getFamilyId()));
	}

	/** Revokes the family the token belongs to (logout). Unknown tokens are ignored. */
	@Transactional
	public void revokeFamilyOf(String rawToken) {
		tokens.findForUpdate(hash(rawToken)).ifPresent(t -> tokens.revokeFamily(t.getFamilyId(), clock.instant()));
	}

	private String issue(User user, UUID family) {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		Instant now = clock.instant();
		tokens.save(new RefreshToken(hash(raw), user, family, now, now.plus(properties.refreshTokenTtl())));
		return raw;
	}

	static String hash(String rawToken) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	public record Rotation(User user, String refreshToken) {
	}

	public static class InvalidRefreshTokenException extends RuntimeException {

		public InvalidRefreshTokenException(String message) {
			super(message);
		}

	}

}
