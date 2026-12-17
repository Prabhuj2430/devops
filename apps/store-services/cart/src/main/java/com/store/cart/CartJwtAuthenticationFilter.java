package com.store.cart;

import com.store.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CartJwtAuthenticationFilter extends JwtAuthenticationFilter {
    public CartJwtAuthenticationFilter(@Value("${JWT_SECRET}") String secret) {
        super(secret);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/cart");
    }
}
