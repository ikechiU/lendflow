package dev.ikechi.lendflow.auth;

import java.util.List;

import dev.ikechi.lendflow.user.UserRepository;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Turns a verified access token into an authentication with {@code ROLE_<role>}. A token whose user no
 * longer exists (the demo was reset) is rejected with 401, so the UI can show its "demo was reset" screen.
 */
@Component
public class UserJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

	public static final String USER_GONE = "user no longer exists";

	private final UserRepository users;

	public UserJwtAuthenticationConverter(UserRepository users) {
		this.users = users;
	}

	@Override
	public AbstractAuthenticationToken convert(Jwt jwt) {
		long userId;
		try {
			userId = Long.parseLong(jwt.getSubject());
		}
		catch (NumberFormatException ex) {
			throw new InvalidBearerTokenException("malformed subject");
		}
		if (!users.existsById(userId)) {
			throw new InvalidBearerTokenException(USER_GONE);
		}
		String role = jwt.getClaimAsString(AccessTokenService.ROLE_CLAIM);
		if (role == null) {
			throw new InvalidBearerTokenException("missing role");
		}
		return new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_" + role)), jwt.getSubject());
	}

}
