package de.anton.wannpasstes;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * Generates unguessable planning IDs: 16 bytes from a cryptographically
 * secure random source, URL-safe Base64 without padding (22 characters).
 */
final class PlanningTokens {

    static final int TOKEN_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    private PlanningTokens() {
    }

    static String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
