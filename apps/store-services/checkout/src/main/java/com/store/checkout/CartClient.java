package com.store.checkout;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class CartClient {
    private final RestClient restClient;

    public CartClient(RestClient.Builder builder,
                      @Value("${CART_URL:http://cart:8080}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public CartResponse getCart(String authorization) {
        CartResponse response = restClient.get().uri("/api/cart")
                .header("Authorization", authorization).retrieve().body(CartResponse.class);
        if (response == null || response.items() == null) {
            throw new IllegalStateException("Cart service returned an invalid response");
        }
        return response;
    }

    public void clearCart(String authorization) {
        restClient.delete().uri("/api/cart").header("Authorization", authorization)
                .retrieve().toBodilessEntity();
    }

    public record CartItem(long productId, String name, BigDecimal price, int quantity) {
    }

    public record CartResponse(List<CartItem> items, BigDecimal total) {
    }
}
