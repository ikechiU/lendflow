package dev.ikechi.lendflow.user;

import dev.ikechi.lendflow.auth.AuthDtos.MeResponse;
import dev.ikechi.lendflow.web.ApiProblemException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Auth")
public class MeController {

	private final UserRepository users;

	public MeController(UserRepository users) {
		this.users = users;
	}

	@GetMapping("/api/v1/me")
	@Operation(summary = "The signed-in user: role and approval limit", security = @SecurityRequirement(name = "bearer"))
	public MeResponse me(Authentication authentication) {
		return users.findById(Long.parseLong(authentication.getName()))
			.map(MeResponse::of)
			.orElseThrow(() -> new ApiProblemException(HttpStatus.UNAUTHORIZED, "Not signed in", "User no longer exists."));
	}

}
