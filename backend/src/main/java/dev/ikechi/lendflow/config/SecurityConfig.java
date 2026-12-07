package dev.ikechi.lendflow.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Baseline security for the API. Stateless, no sessions and no form login.
 * Public: health, API docs and the loan calculator. JWT authentication is added
 * with the auth feature.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain apiSecurity(HttpSecurity http) throws Exception {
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
				// Lets error responses keep their real status instead of becoming 401.
				.requestMatchers("/error").permitAll()
				.anyRequest().authenticated());
		return http.build();
	}

}
