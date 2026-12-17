package com.store.checkout;

import static org.junit.jupiter.api.Assertions.assertThrows;
import com.store.security.JwtAuthenticationFilter;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(value = CheckoutController.class, properties = "JWT_SECRET=test-secret-with-at-least-thirty-two-bytes")
@AutoConfigureMockMvc(addFilters = false)
class CheckoutControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private CheckoutService checkoutService;

    @Test
    void createsOrderFromAuthenticatedCheckoutRequest() throws Exception {
        when(checkoutService.checkout(anyString(), any(CheckoutService.PaymentMethod.class), anyString()))
                .thenReturn(new CheckoutService.OrderSummary(42, "PAID", new BigDecimal("24.50")));

        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", "Bearer valid-token")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"DEMO_APPROVED\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(42))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.total").value(24.50))
                .andExpect(jsonPath("$.paymentMethod").doesNotExist());
    }

    @Test
    void rejectsCheckoutFieldsOtherThanPaymentMethod() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", "Bearer valid-token")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"DEMO_APPROVED\",\"cardNumber\":\"4111111111111111\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsAnyPaymentMethodOutsideTheDemoOptions() throws Exception {
        mockMvc.perform(post("/api/checkout")
                        .header("Authorization", "Bearer valid-token")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paymentMethod\":\"card\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listsOnlyTheAuthenticatedUsersOrders() throws Exception {
        when(checkoutService.getOrders("person@example.com"))
                .thenReturn(java.util.List.of(
                        new CheckoutService.OrderSummary(42, "PAID", new BigDecimal("24.50"))));

        mockMvc.perform(get("/api/orders")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].orderId").value(42))
                .andExpect(jsonPath("$[0].status").value("PAID"))
                .andExpect(jsonPath("$[0].total").value(24.50));
    }

    @Test
    void returnsOrderDetailsById() throws Exception {
        when(checkoutService.getOrder("person@example.com", 42))
                .thenReturn(new CheckoutService.OrderDetails(42, "PAID", new BigDecimal("24.50"),
                        CheckoutService.PaymentMethod.DEMO_APPROVED,
                        java.util.List.of(new CheckoutService.OrderItem(
                                2, "Bottle", new BigDecimal("24.50"), 1))));

        mockMvc.perform(get("/api/orders/42")
                        .requestAttr(JwtAuthenticationFilter.EMAIL_ATTRIBUTE, "person@example.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productId").value(2))
                .andExpect(jsonPath("$.paymentMethod").value("DEMO_APPROVED"));
    }

    @Test
    void rejectsRequestsWithoutAnAuthenticatedEmail() {
        CheckoutController controller = new CheckoutController(checkoutService);

        assertThrows(IllegalStateException.class, () -> controller.orders(new MockHttpServletRequest()));
    }
}
