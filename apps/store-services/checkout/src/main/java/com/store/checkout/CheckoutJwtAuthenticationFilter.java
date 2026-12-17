package com.store.checkout;

import com.store.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CheckoutJwtAuthenticationFilter extends JwtAuthenticationFilter {
    public CheckoutJwtAuthenticationFilter(@Value("${JWT_SECRET}") String secret) {
        super(secret);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.equals("/api/checkout") && !path.equals("/api/orders")
                && !path.startsWith("/api/orders/");
    }
}
