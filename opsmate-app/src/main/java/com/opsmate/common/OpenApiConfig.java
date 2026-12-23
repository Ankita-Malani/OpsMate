package com.opsmate.common;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI: http://localhost:8080/swagger-ui.html  (OpenAPI JSON: /v3/api-docs).
 * Adds the "Authorize" button: username/password in basic mode (local), bearer token in jwt mode (production).
 */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI opsPilotOpenApi(@Value("${opsmate.security.mode:jwt}") String mode) {
        boolean jwt = "jwt".equals(mode);
        SecurityScheme scheme = jwt
                ? new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                : new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic");
        String name = jwt ? "bearer-jwt" : "basic-auth";
        return new OpenAPI()
                .info(new Info()
                        .title("OpsMate AI API")
                        .version("v1")
                        .description("Tenant registry, anomalies, incidents and human-approved remediation. "
                                + (jwt ? "Authorize with an Entra ID access token." : "Local profile: use viewer / approver / admin / acme-admin (see README).")))
                .components(new Components().addSecuritySchemes(name, scheme))
                .addSecurityItem(new SecurityRequirement().addList(name));
    }
}
