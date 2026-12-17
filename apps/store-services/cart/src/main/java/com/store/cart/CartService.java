package com.store.cart;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CartService {
    private final JdbcTemplate jdbcTemplate;
    private final CatalogClient catalogClient;

    public CartService(JdbcTemplate jdbcTemplate, CatalogClient catalogClient) {
        this.jdbcTemplate = jdbcTemplate;
        this.catalogClient = catalogClient;
    }

    public CartResponse getCart(String email) {
        List<CartItem> items = jdbcTemplate.query(
                "SELECT product_id, quantity FROM cart.cart_items WHERE email = ? ORDER BY product_id",
                (result, row) -> toItem(result.getLong("product_id"), result.getInt("quantity")),
                email);
        BigDecimal total = items.stream()
                .map(item -> item.price().multiply(BigDecimal.valueOf(item.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CartResponse(items, total);
    }

    @Transactional
    public void addItem(String email, long productId, int quantity) {
        if (quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Quantity must be positive");
        }
        requireProduct(productId);
        jdbcTemplate.update(
                "INSERT INTO cart.cart_items (email, product_id, quantity) VALUES (?, ?, ?) "
                        + "ON CONFLICT (email, product_id) DO UPDATE "
                        + "SET quantity = cart.cart_items.quantity + EXCLUDED.quantity",
                email, productId, quantity);
    }

    @Transactional
    public void removeItem(String email, long productId) {
        jdbcTemplate.update("DELETE FROM cart.cart_items WHERE email = ? AND product_id = ?",
                email, productId);
    }

    @Transactional
    public void clear(String email) {
        jdbcTemplate.update("DELETE FROM cart.cart_items WHERE email = ?", email);
    }

    private CartItem toItem(long productId, int quantity) {
        CatalogClient.ProductDetails product = requireProduct(productId);
        return new CartItem(productId, product.name(), product.price(), quantity);
    }

    private CatalogClient.ProductDetails requireProduct(long productId) {
        try {
            return catalogClient.getProduct(productId);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
    }

    public record CartItem(long productId, String name, BigDecimal price, int quantity) {
    }

    public record CartResponse(List<CartItem> items, BigDecimal total) {
    }
}
