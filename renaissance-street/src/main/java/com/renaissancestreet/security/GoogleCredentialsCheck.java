package com.renaissancestreet.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

/**
 * Stops startup when the Google credentials are missing. Spring Boot would otherwise use the
 * literal text "${GOOGLE_CLIENT_ID}" and sign-in would only fail once someone tried it.
 */
@Component
class GoogleCredentialsCheck {

    private static final String GOOGLE = "spring.security.oauth2.client.registration.google.";

    GoogleCredentialsCheck(@Value("${" + GOOGLE + "client-id}") String id,
                           @Value("${" + GOOGLE + "client-secret}") String secret) {
        Assert.hasText(id, "GOOGLE_CLIENT_ID must be set");
        Assert.hasText(secret, "GOOGLE_CLIENT_SECRET must be set");
    }
}
