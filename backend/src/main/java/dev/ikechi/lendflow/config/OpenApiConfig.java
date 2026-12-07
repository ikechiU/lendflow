package dev.ikechi.lendflow.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/** Swagger: lets visitors paste an access token from demo-login and call protected endpoints. */
@Configuration(proxyBeanMethods = false)
@OpenAPIDefinition(info = @Info(title = "LendFlow API", version = "v1",
		description = "Loan origination and servicing. Demo data only; resets nightly at 03:00 UTC."))
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class OpenApiConfig {
}
