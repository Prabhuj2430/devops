package com.store.checkout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CheckoutServiceTest {
    private static final String EMAIL = "buyer@example.test";
    private static final String AUTHORIZATION = "Bearer test-token";

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private CartClient cartClient;

    @Mock
    private CatalogClient catalogClient;

    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private CheckoutService checkoutService;

    @Test
    void approvedCheckoutPersistsCatalogPricesAndClearsCart() {
        prepareCart(2);
        runTransaction();
        returnGeneratedOrderId(42L, "DEMO_APPROVED", "PAID", new BigDecimal("25.00"));

        CheckoutService.OrderSummary order = checkoutService.checkout(
                EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION);

        assertEquals(new CheckoutService.OrderSummary(42, "PAID", new BigDecimal("25.00")), order);
        verify(jdbcTemplate).update(anyString(), eq(42L), eq(7L), eq("Bottle"),
                eq(new BigDecimal("12.50")), eq(2));
        verify(cartClient).clearCart(AUTHORIZATION);
    }

    @Test
    void declinedCheckoutPersistsDeclinedOrderButKeepsCart() {
        prepareCart(1);
        runTransaction();
        returnGeneratedOrderId(43L, "DEMO_DECLINED", "DECLINED", new BigDecimal("12.50"));

        CheckoutService.OrderSummary order = checkoutService.checkout(
                EMAIL, CheckoutService.PaymentMethod.DEMO_DECLINED, AUTHORIZATION);

        assertEquals(new CheckoutService.OrderSummary(43, "DECLINED", new BigDecimal("12.50")), order);
        verify(cartClient, never()).clearCart(AUTHORIZATION);
    }

    @Test
    void rejectsEmptyCartAndInvalidQuantities() {
        when(cartClient.getCart(AUTHORIZATION)).thenReturn(new CartClient.CartResponse(List.of(), BigDecimal.ZERO));
        ResponseStatusException emptyCart = assertThrows(ResponseStatusException.class,
                () -> checkoutService.checkout(EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION));
        assertEquals(409, emptyCart.getStatusCode().value());

        when(cartClient.getCart(AUTHORIZATION)).thenReturn(new CartClient.CartResponse(
                List.of(new CartClient.CartItem(7, "Bottle", new BigDecimal("12.50"), 0)), BigDecimal.ZERO));
        assertThrows(IllegalStateException.class,
                () -> checkoutService.checkout(EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION));
    }

    @Test
    void mapsMissingCatalogProductToNotFound() {
        when(cartClient.getCart(AUTHORIZATION)).thenReturn(new CartClient.CartResponse(
                List.of(new CartClient.CartItem(99, "Missing", BigDecimal.ONE, 1)), BigDecimal.ONE));
        doThrow(new IllegalArgumentException("missing")).when(catalogClient).getProduct(99L);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> checkoutService.checkout(EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION));

        assertEquals(404, error.getStatusCode().value());
    }

    @Test
    void rejectsTransactionsThatReturnNoOrderOrGeneratedId() {
        prepareCart(1);
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenReturn(null);
        assertThrows(IllegalStateException.class,
                () -> checkoutService.checkout(EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION));

        runTransaction();
        doAnswer(invocation -> 1).when(jdbcTemplate)
                .update(any(PreparedStatementCreator.class), any(KeyHolder.class));
        assertThrows(IllegalStateException.class,
                () -> checkoutService.checkout(EMAIL, CheckoutService.PaymentMethod.DEMO_APPROVED, AUTHORIZATION));
    }

    @Test
    void listsOrdersAndLoadsTheirItems() throws Exception {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            RowMapper<?> mapper = invocation.getArgument(1);
            ResultSet row = org.mockito.Mockito.mock(ResultSet.class);
            if (sql.contains("payment_method")) {
                when(row.getLong("id")).thenReturn(42L);
                when(row.getString("status")).thenReturn("PAID");
                when(row.getBigDecimal("total")).thenReturn(new BigDecimal("12.50"));
                when(row.getString("payment_method")).thenReturn("DEMO_APPROVED");
            } else if (sql.contains("order_items")) {
                when(row.getLong("product_id")).thenReturn(7L);
                when(row.getString("name")).thenReturn("Bottle");
                when(row.getBigDecimal("unit_price")).thenReturn(new BigDecimal("12.50"));
                when(row.getInt("quantity")).thenReturn(1);
            } else {
                when(row.getLong("id")).thenReturn(42L);
                when(row.getString("status")).thenReturn("PAID");
                when(row.getBigDecimal("total")).thenReturn(new BigDecimal("12.50"));
            }
            return List.of(mapper.mapRow(row, 0));
        });

        List<CheckoutService.OrderSummary> orders = checkoutService.getOrders(EMAIL);
        CheckoutService.OrderDetails details = checkoutService.getOrder(EMAIL, 42L);

        assertEquals("PAID", orders.getFirst().status());
        assertEquals(7L, details.items().getFirst().productId());
        assertEquals(CheckoutService.PaymentMethod.DEMO_APPROVED, details.paymentMethod());
    }

    @Test
    void returnsNotFoundForAnOrderThatDoesNotBelongToTheUser() {
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> checkoutService.getOrder(EMAIL, 404L));

        assertEquals(404, error.getStatusCode().value());
    }

    private void prepareCart(int quantity) {
        when(cartClient.getCart(AUTHORIZATION)).thenReturn(new CartClient.CartResponse(
                List.of(new CartClient.CartItem(7, "Bottle", new BigDecimal("12.50"), quantity)),
                new BigDecimal("99.00")));
        when(catalogClient.getProduct(7L)).thenReturn(new CatalogClient.Product(
                7, "Bottle", "Reusable bottle", new BigDecimal("12.50"), "bottle.png", "Outdoors", 5));
    }

    private void runTransaction() {
        when(transactionTemplate.execute(any(TransactionCallback.class))).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(null);
        });
    }

    private void returnGeneratedOrderId(long orderId, String paymentMethod, String status, BigDecimal total) {
        doAnswer(invocation -> {
            KeyHolder keyHolder = invocation.getArgument(1);
            PreparedStatementCreator creator = invocation.getArgument(0);
            Connection connection = org.mockito.Mockito.mock(Connection.class);
            PreparedStatement statement = org.mockito.Mockito.mock(PreparedStatement.class);
            when(connection.prepareStatement(anyString(), any(String[].class))).thenReturn(statement);
            creator.createPreparedStatement(connection);
            ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String[]> columns = ArgumentCaptor.forClass(String[].class);
            verify(connection).prepareStatement(sql.capture(), columns.capture());
            assertTrue(sql.getValue().contains("INSERT INTO orders.orders"));
            assertArrayEquals(new String[]{"id"}, columns.getValue());
            verify(statement).setString(1, EMAIL);
            verify(statement).setString(2, paymentMethod);
            verify(statement).setString(3, status);
            verify(statement).setBigDecimal(4, total);
            keyHolder.getKeyList().add(Map.of("id", orderId));
            return 1;
        }).when(jdbcTemplate).update(any(PreparedStatementCreator.class), any(KeyHolder.class));
    }
}
