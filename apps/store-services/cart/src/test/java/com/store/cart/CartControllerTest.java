package com.store.cart;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = CartController.class, properties = "JWT_SECRET=test-secret-with-at-least-thirty-two-bytes")
@AutoConfigureMockMvc(addFilters = false)
class CartControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CartService cartService;

    @Test
    void returnsItemsAndTotal() throws Exception {
        when(cartService.getCart("person@example.com")).thenReturn(new CartService.CartResponse(
                List.of(new CartService.CartItem(3, "Tote", new BigDecimal("18.00"), 2)),
                new BigDecimal("36.00")));

        mockMvc.perform(get("/api/cart").requestAttr(
                        JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productId").value(3))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.total").value(36.00));
    }
}
