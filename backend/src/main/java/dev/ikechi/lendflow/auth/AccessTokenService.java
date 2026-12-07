package dev.ikechi.lendflow.auth;

import java.time.Clock;
import java.time.Instant;

import dev.ikechi.lendflow.user.User;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/** Issues short-lived HS256 access tokens: {@code sub} = user id, {@code role} = the user's role. */
@Service
public class AccessTokenService {

	public static final String ROLE_CLAIM = "role";

	private final JwtEncoder encoder;

	private final AuthProperties properties;

	private final Clock clock;

	public AccessTokenService(JwtEncoder encoder, AuthProperties properties, Clock clock) {
		this.encoder = encoder;
		this.properties = properties;
		this.clock = clock;
	}

	public IssuedAccessToken issue(User user) {
		Instant now = clock.instant();
		Instant expiresAt = now.plus(properties.accessTokenTtl());
		JwtClaimsSet claims = JwtClaimsSet.builder()
			.issuer(properties.issuer())
			.subject(String.valueOf(user.getId()))
			.issuedAt(now)
			.expiresAt(expiresAt)
			.claim(ROLE_CLAIM, user.getRole().name())
			.build();
		String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
			.getTokenValue();
		return new IssuedAccessToken(token, now, expiresAt);
	}

	public record IssuedAccessToken(String value, Instant issuedAt, Instant expiresAt) {

		/** Lifetime in seconds, for the {@code expiresIn} field. */
		public long lifetimeSeconds() {
			return java.time.Duration.between(issuedAt, expiresAt).toSeconds();
		}

	}

}
