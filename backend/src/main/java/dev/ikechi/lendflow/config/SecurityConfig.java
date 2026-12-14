package dev.ikechi.lendflow.config;

import dev.ikechi.lendflow.auth.UserJwtAuthenticationConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * API security. Stateless: no sessions, no form login. Requests authenticate with a short-lived
 * JWT access token in the Authorization header; the refresh token travels only in an HttpOnly
 * cookie scoped to /api/v1/auth. Public: health, API docs, the loan calculator and sign-in.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http, UserJwtAuthenticationConverter jwtConverter) throws Exception {
		http
			.csrf(csrf -> csrf.disable())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(basic -> basic.disable())
			.formLogin(form -> form.disable())
			.exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
			.authorizeHttpRequests(auth -> auth
				.requestMatchers("/api/health", "/api/health/**").permitAll()
				.requestMatchers("/api/docs", "/api/docs/**", "/api/swagger-ui/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/schedule/preview").permitAll()
				// Sign-in endpoints. demo-login is only mapped when the demo profile is active.
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
						"/api/v1/auth/refresh", "/api/v1/auth/logout", "/api/v1/auth/demo-login").permitAll()
				// Stripe's webhook: no user, authenticated by its Stripe-Signature header instead.
				.requestMatchers(HttpMethod.POST, "/api/v1/webhooks/stripe").permitAll()
				// Links in emails: the token in the body is the credential.
				.requestMatchers(HttpMethod.POST, "/api/v1/email/confirm", "/api/v1/email/unsubscribe").permitAll()
				// Lets error responses keep their real status instead of becoming 401.
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated())
			// Access tokens: Authorization: Bearer <JWT>, HS256, 15 minutes.
			.oauth2ResourceServer(oauth -> oauth
				.bearerTokenResolver(bearerTokenResolver())
				.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter)));
		return http.build();
	}

	/**
	 * Ignores the Authorization header on sign-in endpoints and the public calculator, so a stale or
	 * expired access token cannot block a refresh, a new login or a price quote.
	 */
	static BearerTokenResolver bearerTokenResolver() {
		DefaultBearerTokenResolver standard = new DefaultBearerTokenResolver();
		return request -> {
			String path = request.getRequestURI();
			if (path.startsWith("/api/v1/auth/") || path.equals("/api/v1/schedule/preview")) {
				return null;
			}
			return standard.resolve(request);
		};
	}

}
