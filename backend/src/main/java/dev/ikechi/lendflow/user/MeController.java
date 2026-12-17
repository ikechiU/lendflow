package dev.ikechi.lendflow.user;

import dev.ikechi.lendflow.auth.AuthDtos.MeResponse;
import dev.ikechi.lendflow.auth.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth")
public class MeController {

	private final AuthService auth;

	public MeController(AuthService auth) {
		this.auth = auth;
	}

	@GetMapping("/api/v1/me")
	@Operation(summary = "The signed-in user: role and approval limit", security = @SecurityRequirement(name = "bearer"))
	public MeResponse me(Authentication authentication) {
		return MeResponse.of(auth.signedIn(Long.parseLong(authentication.getName())));
	}

}
