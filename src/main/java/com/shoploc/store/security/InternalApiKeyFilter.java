package com.shoploc.store.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates the calls between services on /internal/**: the X-Internal-Api-Key header must contain the
 * key shared by the services. Without a configured key, nobody is authenticated, so every call gets 401.
 * Not a Spring bean on purpose: it only runs in the security chain of /internal/**.
 */
public class InternalApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Api-Key";
    public static final String ROLE = "INTERNAL_SERVICE";
    /** Name of the security scheme of the internal key in the OpenAPI document. */
    public static final String OPENAPI_SCHEME = "internalApiKey";

    /** Hash of the configured key, or null when no key is configured. */
    private final byte[] expectedDigest;

    public InternalApiKeyFilter(String apiKey) {
        this.expectedDigest = apiKey == null || apiKey.isBlank() ? null : digest(apiKey);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        if (expectedDigest != null && provided != null && MessageDigest.isEqual(expectedDigest, digest(provided))) {
            SecurityContextHolderStrategy holder = SecurityContextHolder.getContextHolderStrategy();
            SecurityContext context = holder.createEmptyContext();
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    "internal-service", null, List.of(new SimpleGrantedAuthority("ROLE_" + ROLE))));
            holder.setContext(context);
        }
        chain.doFilter(request, response);
    }

    /** The hashes are compared, so the comparison takes the same time whatever the key sent. */
    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
