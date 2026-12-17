package com.store.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class JwtAuthenticationFilterTest {
    private static final String SECRET = "test-secret-with-at-least-thirty-two-bytes";
    private final TestFilter filter = new TestFilter(SECRET);

    @Test
    void rejectsMissingAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = request("/protected");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("Unauthorized"));
        assertNull(chain.getRequest());
    }

    @Test
    void rejectsInvalidToken() throws Exception {
        MockHttpServletRequest request = request("/protected");
        request.addHeader("Authorization", "Bearer invalid");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals(401, response.getStatus());
    }

    @Test
    void acceptsValidTokenAndStoresAuthenticatedEmail() throws Exception {
        MockHttpServletRequest request = request("/protected");
        request.addHeader("Authorization", "Bearer " + token("buyer@example.test"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals("buyer@example.test", request.getAttribute(JwtAuthenticationFilter.EMAIL_ATTRIBUTE));
        assertEquals(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void skipsUnprotectedPaths() throws Exception {
        MockHttpServletRequest request = request("/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(request, chain.getRequest());
        assertEquals(200, response.getStatus());
    }

    @Test
    void requiresStrongSigningSecret() {
        assertThrows(IllegalStateException.class, () -> new TestFilter("short"));
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }

    private String token(String subject) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject(subject).signWith(key).compact();
    }

    private static final class TestFilter extends JwtAuthenticationFilter {
        private TestFilter(String secret) {
            super(secret);
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            return !request.getRequestURI().startsWith("/protected");
        }
    }
}
