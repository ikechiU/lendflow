package dev.ikechi.lendflow.notify;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/** Random link tokens. Confirmation tokens are stored only as SHA-256 hashes. */
final class Tokens {

	private static final SecureRandom RANDOM = new SecureRandom();

	private Tokens() {
	}

	static String random() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String sha256(String token) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	/** "ib…@gmail.com": enough for someone to recognise their own address, not to read someone else's. */
	static String mask(String email) {
		int at = email.indexOf('@');
		if (at < 0) {
			return "…";
		}
		String local = email.substring(0, at);
		return local.substring(0, Math.min(2, local.length())) + "…" + email.substring(at);
	}

}
