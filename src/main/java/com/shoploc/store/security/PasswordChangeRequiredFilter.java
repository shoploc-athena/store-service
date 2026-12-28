package com.shoploc.store.security;

import java.io.IOException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Refuses restricted tokens (GLOP-184). The user-service issues a token with the claim pwd_change_required
 * when the password must be changed at first login. Such a token only allows the password change, which is
 * done in the user-service: here, every request that presents it gets 403 PASSWORD_CHANGE_REQUIRED.
 * Runs after the JWT has been checked, so an invalid token still gets 401.
 * Not a Spring bean on purpose: it only runs in the security chain of the user routes (see SecurityConfig).
 */
public class PasswordChangeRequiredFilter extends OncePerRequestFilter {

    /** Claim name fixed by the user-service. A normal token does not carry it at all. */
    public static final String CLAIM = "pwd_change_required";

    private final ProblemJsonHandlers handlers;

    public PasswordChangeRequiredFilter(ProblemJsonHandlers handlers) {
        this.handlers = handlers;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (hasRestrictedToken()) {
            handlers.passwordChangeRequired(response);
            return;
        }
        chain.doFilter(request, response);
    }

    private static boolean hasRestrictedToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication instanceof JwtAuthenticationToken jwtAuthentication
                && Boolean.TRUE.equals(jwtAuthentication.getToken().getClaimAsBoolean(CLAIM));
    }
}
