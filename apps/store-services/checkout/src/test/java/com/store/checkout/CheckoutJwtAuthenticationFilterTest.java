package com.store.checkout;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CheckoutJwtAuthenticationFilterTest {
    @Test
    void appliesJwtAuthenticationOnlyToCheckoutAndOrderRoutes() {
        CheckoutJwtAuthenticationFilter filter =
                new CheckoutJwtAuthenticationFilter("test-secret-with-at-least-thirty-two-bytes");

        assertFalse(filter.shouldNotFilter(request("/api/checkout")));
        assertFalse(filter.shouldNotFilter(request("/api/orders")));
        assertFalse(filter.shouldNotFilter(request("/api/orders/42")));
        assertTrue(filter.shouldNotFilter(request("/api/cart")));
    }

    private HttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }
}
