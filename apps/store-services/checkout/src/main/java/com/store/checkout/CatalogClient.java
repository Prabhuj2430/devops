package com.store.checkout;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class CatalogClient {
    private final RestClient restClient;

    public CatalogClient(RestClient.Builder builder,
                         @Value("${CATALOG_URL:http://catalog:8080}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    public Product getProduct(long productId) {
        List<Product> products = restClient.get().uri("/api/products")
                .retrieve().body(new org.springframework.core.ParameterizedTypeReference<>() { });
        if (products == null) {
            throw new IllegalStateException("Catalog returned no product list");
        }
        return products.stream().filter(product -> product.id() == productId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Product not found"));
    }

    public record Product(long id, String name, String description, BigDecimal price,
                          String image, String category, int stock) {
    }
}
