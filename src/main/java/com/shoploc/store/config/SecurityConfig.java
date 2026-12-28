package com.shoploc.store.config;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import jakarta.servlet.DispatcherType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import com.shoploc.store.security.InternalApiKeyFilter;
import com.shoploc.store.security.PasswordChangeRequiredFilter;
import com.shoploc.store.security.ProblemJsonHandlers;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type;

@Configuration
@ConditionalOnWebApplication(type = Type.SERVLET)
@EnableConfigurationProperties({ShoplocProperties.class, InternalApiProperties.class})
public class SecurityConfig {

    private static final Logger LOG = LoggerFactory.getLogger(SecurityConfig.class);

    /** Checks signature, expiration and city of every token received (the user-service signs them). */
    @Bean
    public JwtDecoder jwtDecoder(ShoplocProperties properties) {
        SecretKey key = new SecretKeySpec(properties.jwt().secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        OAuth2TokenValidator<Jwt> cityValidator = token -> properties.city().equals(token.getClaimAsString("city"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Token issued for another city", null));

        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), cityValidator));
        return decoder;
    }

    /**
     * Calls between services (/internal/**): authenticated by the internal key only, never by a user token.
     * This chain is checked before the main one. The nginx gateway does not forward /internal.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain internalApiFilterChain(HttpSecurity http, InternalApiProperties properties,
                                                      ProblemJsonHandlers handlers) {
        if (!properties.enabled()) {
            LOG.warn("INTERNAL_API_KEY is not set: every call to /internal/** will be refused with 401");
        }
        http
                .securityMatcher("/internal/**")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.disable())
                .addFilterBefore(new InternalApiKeyFilter(properties.apiKey()), AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole(InternalApiKeyFilter.ROLE))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(handlers.internalKeyRequired())
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, ProblemJsonHandlers handlers) {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // The order matters: the first matching rule wins.
                        // Error pages (uncaught exception, sendError) keep their real status instead of 401.
                        // Only the server makes ERROR dispatches: a client calling /error still needs a token.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // Before the public "/api/stores/{id}", which would also match "/api/stores/mine"
                        .requestMatchers(HttpMethod.GET, "/api/stores/mine").hasRole("MERCHANT")
                        // Public routes
                        .requestMatchers(HttpMethod.GET, "/api/products/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/articles/*/images/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/stores/{id}", "/api/stores/{id}/opening-hours").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/stores/*/articles/*/stock").permitAll()
                        .requestMatchers("/actuator/health/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // Reservations belong to order-service only. No user token has this role, so customers
                        // and merchants get 403. How order-service gets its token is a separate ticket.
                        .requestMatchers(HttpMethod.POST, "/api/stores/*/articles/*/stock/reservations",
                                "/api/stores/*/articles/*/stock/reservations/*/*").hasRole("ORDER_SERVICE")
                        // Merchant routes
                        .requestMatchers("/api/stores/**").hasRole("MERCHANT")
                        // Everything else needs a valid token
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter()))
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers))
                // Right after the token is checked: a restricted token gets 403, even on a public route.
                .addFilterAfter(new PasswordChangeRequiredFilter(handlers), BearerTokenAuthenticationFilter.class)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(handlers)
                        .accessDeniedHandler(handlers));
        return http.build();
    }

    /** Turns the "role" and "permissions" claims into ROLE_xxx and PERM_xxx rights. */
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(token -> {
            List<GrantedAuthority> authorities = new ArrayList<>();
            String role = token.getClaimAsString("role");
            if (role != null) {
                authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
            }
            List<String> permissions = token.getClaimAsStringList("permissions");
            if (permissions != null) {
                permissions.forEach(permission -> authorities.add(new SimpleGrantedAuthority("PERM_" + permission)));
            }
            return authorities;
        });
        return converter;
    }
}
