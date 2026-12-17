package com.store.checkout;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CheckoutService {
    private final JdbcTemplate jdbcTemplate;
    private final CartClient cartClient;
    private final CatalogClient catalogClient;
    private final TransactionTemplate transactionTemplate;

    public CheckoutService(JdbcTemplate jdbcTemplate, CartClient cartClient,
                           CatalogClient catalogClient, TransactionTemplate transactionTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.cartClient = cartClient;
        this.catalogClient = catalogClient;
        this.transactionTemplate = transactionTemplate;
    }

    public OrderSummary checkout(String email, PaymentMethod paymentMethod, String authorization) {
        CartClient.CartResponse cart = cartClient.getCart(authorization);
        if (cart.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cannot checkout an empty cart");
        }

        List<PurchaseLine> lines = cart.items().stream().map(this::authoritativeLine).toList();
        BigDecimal total = lines.stream()
                .map(line -> line.price().multiply(BigDecimal.valueOf(line.quantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        String status = paymentMethod == PaymentMethod.DEMO_APPROVED ? "PAID" : "DECLINED";
        OrderSummary order = transactionTemplate.execute(
                transaction -> saveOrder(email, paymentMethod, status, total, lines));
        if (order == null) {
            throw new IllegalStateException("Order transaction did not return an order");
        }
        if (paymentMethod == PaymentMethod.DEMO_APPROVED) {
            cartClient.clearCart(authorization);
        }
        return order;
    }

    public List<OrderSummary> getOrders(String email) {
        return jdbcTemplate.query(
                "SELECT id, status, total FROM orders.orders WHERE email = ? "
                        + "ORDER BY created_at DESC, id DESC",
                (result, row) -> new OrderSummary(
                        result.getLong("id"), result.getString("status"),
                        result.getBigDecimal("total")),
                email);
    }

    public OrderDetails getOrder(String email, long orderId) {
        List<OrderHeader> headers = jdbcTemplate.query(
                "SELECT id, status, total, payment_method FROM orders.orders "
                        + "WHERE id = ? AND email = ?",
                (result, row) -> new OrderHeader(
                        result.getLong("id"), result.getString("status"),
                        result.getBigDecimal("total"), PaymentMethod.valueOf(
                                result.getString("payment_method"))),
                orderId, email);
        if (headers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found");
        }
        OrderHeader header = headers.getFirst();
        List<OrderItem> items = jdbcTemplate.query(
                "SELECT product_id, name, unit_price, quantity FROM orders.order_items "
                        + "WHERE order_id = ? ORDER BY id",
                (result, row) -> new OrderItem(
                        result.getLong("product_id"), result.getString("name"),
                        result.getBigDecimal("unit_price"), result.getInt("quantity")),
                orderId);
        return new OrderDetails(header.orderId(), header.status(), header.total(),
                header.paymentMethod(), items);
    }

    private PurchaseLine authoritativeLine(CartClient.CartItem item) {
        if (item.quantity() <= 0) {
            throw new IllegalStateException("Cart contains an invalid quantity");
        }
        CatalogClient.Product product;
        try {
            product = catalogClient.getProduct(item.productId());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cart product not found");
        }
        return new PurchaseLine(product.id(), product.name(), product.price(), item.quantity());
    }

    private OrderSummary saveOrder(String email, PaymentMethod paymentMethod, String status,
                                   BigDecimal total, List<PurchaseLine> lines) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO orders.orders (email, payment_method, status, total) "
                            + "VALUES (?, ?, ?, ?)",
                    new String[]{"id"});
            statement.setString(1, email);
            statement.setString(2, paymentMethod.name());
            statement.setString(3, status);
            statement.setBigDecimal(4, total);
            return statement;
        }, keyHolder);
        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("Order ID was not generated");
        }
        long orderId = generatedId.longValue();
        for (PurchaseLine line : lines) {
            jdbcTemplate.update(
                    "INSERT INTO orders.order_items "
                            + "(order_id, product_id, name, unit_price, quantity) VALUES (?, ?, ?, ?, ?)",
                    orderId, line.productId(), line.name(), line.price(), line.quantity());
        }
        return new OrderSummary(orderId, status, total);
    }

    public enum PaymentMethod {
        DEMO_APPROVED,
        DEMO_DECLINED
    }

    private record PurchaseLine(long productId, String name, BigDecimal price, int quantity) {
    }

    private record OrderHeader(long orderId, String status, BigDecimal total,
                               PaymentMethod paymentMethod) {
    }

    public record OrderItem(long productId, String name, BigDecimal price, int quantity) {
    }

    public record OrderSummary(long orderId, String status, BigDecimal total) {
    }

    public record OrderDetails(long orderId, String status, BigDecimal total,
                               PaymentMethod paymentMethod, List<OrderItem> items) {
    }
}
