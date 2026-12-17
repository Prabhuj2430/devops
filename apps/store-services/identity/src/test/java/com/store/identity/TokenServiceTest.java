package com.store.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class TokenServiceTest {
    private static final String SECRET = "test-secret-with-at-least-thirty-two-bytes";

    @Test
    void issuedTokenContainsTheEmailSubject() {
        TokenService tokenService = new TokenService(SECRET);

        assertEquals("buyer@example.test", tokenService.subject(tokenService.issue("buyer@example.test")));
    }

    @Test
    void rejectsTokensSignedWithAnotherKey() {
        TokenService issuer = new TokenService(SECRET);
        TokenService verifier = new TokenService("another-test-secret-with-at-least-32-bytes");

        assertThrows(JwtException.class, () -> verifier.subject(issuer.issue("buyer@example.test")));
    }

    @Test
    void requiresStrongSigningSecret() {
        assertThrows(IllegalStateException.class, () -> new TokenService("short"));
    }
}
