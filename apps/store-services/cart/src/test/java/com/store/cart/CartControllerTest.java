package com.store.cart;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.store.security.JwtAuthenticationFilter;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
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

    @Test
    void addsItemsForTheAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/cart/items")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":3,\"quantity\":2}"))
                .andExpect(status().isNoContent());

        verify(cartService).addItem("person@example.com", 3, 2);
    }

    @Test
    void removesItemsAndClearsCartForTheAuthenticatedUser() throws Exception {
        mockMvc.perform(delete("/api/cart/items/3")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com"))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/api/cart")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com"))
                .andExpect(status().isNoContent());

        verify(cartService).removeItem("person@example.com", 3);
        verify(cartService).clear("person@example.com");
    }

    @Test
    void rejectsRequestsWithoutAnAuthenticatedEmail() throws Exception {
        CartController controller = new CartController(cartService);
        assertThrows(IllegalStateException.class,
                () -> controller.getCart(new MockHttpServletRequest()));
    }
}
