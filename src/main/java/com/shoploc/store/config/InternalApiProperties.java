package com.shoploc.store.config;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Key shared by the services for the calls on /internal/** (environment variable INTERNAL_API_KEY).
 * Empty: the internal routes refuse every call (401) and the rest of the service works normally.
 * Set: it must contain at least 32 bytes, otherwise the service refuses to start.
 */
@ConfigurationProperties(prefix = "shoploc.internal")
public record InternalApiProperties(String apiKey) {

    private static final int MIN_KEY_BYTES = 32;

    public InternalApiProperties {
        if (isSet(apiKey) && apiKey.getBytes(StandardCharsets.UTF_8).length < MIN_KEY_BYTES) {
            throw new IllegalStateException("INTERNAL_API_KEY must contain at least 32 bytes");
        }
    }

    /** False when no key is configured: then no call can reach the internal routes. */
    public boolean enabled() {
        return isSet(apiKey);
    }

    private static boolean isSet(String value) {
        return value != null && !value.isBlank();
    }
}
