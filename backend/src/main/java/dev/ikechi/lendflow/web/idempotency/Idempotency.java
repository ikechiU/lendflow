package dev.ikechi.lendflow.web.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;

import dev.ikechi.lendflow.web.ApiProblemException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Idempotency-Key support. Callers run inside their own transaction and serialize on the resource
 * they change (e.g. a loan row lock), so "look up, act, remember" cannot interleave for one key.
 */
@Service
public class Idempotency {

	public static final String HEADER = "Idempotency-Key";

	public static final int MAX_LENGTH = 100;

	private final IdempotencyKeyRepository keys;

	private final Clock clock;

	public Idempotency(IdempotencyKeyRepository keys, Clock clock) {
		this.keys = keys;
		this.clock = clock;
	}

	/** Rejects a missing or oversized key with 400. */
	public static String require(String key) {
		if (key == null || key.isBlank()) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Idempotency-Key required",
					"Send an Idempotency-Key header (for example a UUID) so a retried request is not applied twice.");
		}
		if (key.length() > MAX_LENGTH) {
			throw new ApiProblemException(HttpStatus.BAD_REQUEST, "Idempotency-Key too long",
					"Idempotency-Key must be at most " + MAX_LENGTH + " characters.");
		}
		return key.trim();
	}

	/**
	 * The resource a previous request with this key produced, if any. The same key with a different
	 * request is a client bug and gets 422.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<IdempotencyKey> previous(long userId, String key, String requestHash) {
		Optional<IdempotencyKey> found = keys.findByUserIdAndIdempotencyKey(userId, key);
		found.ifPresent(k -> {
			if (!k.getRequestHash().equals(requestHash)) {
				throw new ApiProblemException(HttpStatus.UNPROCESSABLE_CONTENT, "Idempotency-Key reused",
						"This Idempotency-Key was already used for a different request.");
			}
		});
		return found;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void remember(long userId, String key, String requestHash, int status, long resourceId) {
		keys.save(new IdempotencyKey(key, userId, requestHash, status, resourceId, clock.instant()));
	}

	/** SHA-256 of the request's identifying parts, as hex. */
	public static String hash(Object... parts) {
		StringBuilder canonical = new StringBuilder();
		for (Object part : parts) {
			canonical.append(part == null ? "\u0000" : part.toString()).append('\u001f');
		}
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256")
				.digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
