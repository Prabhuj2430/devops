package com.store.cart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {
    private static final String EMAIL = "buyer@example.test";

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private CatalogClient catalogClient;

    @InjectMocks
    private CartService cartService;

    @Test
    void buildsCartItemsAndCalculatesTotalFromCatalogPrices() {
        when(catalogClient.getProduct(7L)).thenReturn(product(7L));
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), eq(EMAIL))).thenAnswer(invocation -> {
            RowMapper<CartService.CartItem> mapper = invocation.getArgument(1);
            ResultSet row = org.mockito.Mockito.mock(ResultSet.class);
            when(row.getLong("product_id")).thenReturn(7L);
            when(row.getInt("quantity")).thenReturn(2);
            return List.of(mapper.mapRow(row, 0));
        });

        CartService.CartResponse response = cartService.getCart(EMAIL);

        assertEquals(1, response.items().size());
        assertEquals("Bottle", response.items().getFirst().name());
        assertEquals(new BigDecimal("25.00"), response.total());
    }

    @Test
    void addsOnlyPositiveQuantitiesForKnownProducts() {
        when(catalogClient.getProduct(7L)).thenReturn(product(7L));

        cartService.addItem(EMAIL, 7L, 3);

        verify(jdbcTemplate).update(anyString(), eq(EMAIL), eq(7L), eq(3));
    }

    @Test
    void rejectsNonpositiveQuantitiesAndUnknownProducts() {
        ResponseStatusException invalidQuantity = assertThrows(ResponseStatusException.class,
                () -> cartService.addItem(EMAIL, 7L, 0));
        assertEquals(400, invalidQuantity.getStatusCode().value());

        doThrow(new IllegalArgumentException("missing")).when(catalogClient).getProduct(99L);
        ResponseStatusException missingProduct = assertThrows(ResponseStatusException.class,
                () -> cartService.addItem(EMAIL, 99L, 1));
        assertEquals(404, missingProduct.getStatusCode().value());
    }

    @Test
    void removesOneItemOrClearsTheWholeCart() {
        cartService.removeItem(EMAIL, 7L);
        cartService.clear(EMAIL);

        verify(jdbcTemplate).update(anyString(), eq(EMAIL), eq(7L));
        verify(jdbcTemplate).update(anyString(), eq(EMAIL));
    }

    private CatalogClient.ProductDetails product(long id) {
        return new CatalogClient.ProductDetails(
                id, "Bottle", "Reusable bottle", new BigDecimal("12.50"), "bottle.png", "Outdoors", 5);
    }
}
