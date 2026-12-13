package com.shoploc.store.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import com.shoploc.store.config.InternalApiProperties;

/** Start-up rules of INTERNAL_API_KEY and behaviour of the filter when no key is configured. */
class InternalApiKeyTest {

    private static final String KEY = "test-internal-key-test-internal-key-test";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void serviceRefusesToStartWithAShortKey() {
        assertThatThrownBy(() -> new InternalApiProperties("too-short"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INTERNAL_API_KEY");
    }

    @Test
    void missingKeyDisablesTheInternalRoutesWithoutBlockingTheStart() {
        assertThat(new InternalApiProperties(null).enabled()).isFalse();
        assertThat(new InternalApiProperties(" ").enabled()).isFalse();
        assertThat(new InternalApiProperties(KEY).enabled()).isTrue();
    }

    @Test
    void withoutConfiguredKeyNobodyIsAuthenticated() throws Exception {
        assertThat(authenticatedWith(new InternalApiKeyFilter(""), "")).isFalse();
        assertThat(authenticatedWith(new InternalApiKeyFilter(null), "anything")).isFalse();
    }

    @Test
    void theRightKeyAuthenticatesAsAnInternalService() throws Exception {
        assertThat(authenticatedWith(new InternalApiKeyFilter(KEY), KEY)).isTrue();
        assertThat(authenticatedWith(new InternalApiKeyFilter(KEY), KEY.toUpperCase())).isFalse();
    }

    /** Runs the filter and tells whether the request went on authenticated with ROLE_INTERNAL_SERVICE. */
    private static boolean authenticatedWith(InternalApiKeyFilter filter, String headerValue) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/stock-reservations");
        request.addHeader(InternalApiKeyFilter.HEADER, headerValue);
        boolean[] authenticated = {false};
        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                var authentication = SecurityContextHolder.getContext().getAuthentication();
                authenticated[0] = authentication != null && authentication.getAuthorities().stream()
                        .anyMatch(authority -> "ROLE_INTERNAL_SERVICE".equals(authority.getAuthority()));
            }
        });
        return authenticated[0];
    }
}
