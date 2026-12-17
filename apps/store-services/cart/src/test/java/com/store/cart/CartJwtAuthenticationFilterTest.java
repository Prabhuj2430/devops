package com.store.cart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CartJwtAuthenticationFilterTest {
    @Test
    void appliesJwtAuthenticationOnlyToCartRoutes() {
        CartJwtAuthenticationFilter filter =
                new CartJwtAuthenticationFilter("test-secret-with-at-least-thirty-two-bytes");

        assertFalse(filter.shouldNotFilter(request("/api/cart")));
        assertFalse(filter.shouldNotFilter(request("/api/cart/items")));
        assertTrue(filter.shouldNotFilter(request("/health")));
    }

    private HttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }
}
