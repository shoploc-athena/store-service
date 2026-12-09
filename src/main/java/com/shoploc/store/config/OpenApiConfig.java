package com.shoploc.store.config;

import org.springframework.context.annotation.Configuration;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import com.shoploc.store.security.InternalApiKeyFilter;

/**
 * Describes the authentication in Swagger:
 * a Bearer token (JWT) sent in the Authorization header for the public API,
 * the internal key sent in the X-Internal-Api-Key header for the calls between services (/internal/**).
 */
@Configuration
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SecurityScheme(name = OpenApiConfig.INTERNAL_KEY, type = SecuritySchemeType.APIKEY, in = SecuritySchemeIn.HEADER,
        paramName = InternalApiKeyFilter.HEADER, description = "Key shared by the services (INTERNAL_API_KEY)")
public class OpenApiConfig {

    public static final String INTERNAL_KEY = "internalApiKey";
}
