package de.anton.wannpasstes;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Planning IDs must not be guessable (round 4, criterion C4). */
class PlanningTokensTests {

    private static final Pattern URL_SAFE = Pattern.compile("[A-Za-z0-9_-]+");

    @Test
    void createsLongUrlSafeTokens() {
        String token = PlanningTokens.newToken();

        assertEquals(22, token.length());
        assertTrue(URL_SAFE.matcher(token).matches(), token);
    }

    @Test
    void createsDistinctTokens() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 2_000; i++) {
            tokens.add(PlanningTokens.newToken());
        }
        assertEquals(2_000, tokens.size());
    }
}
