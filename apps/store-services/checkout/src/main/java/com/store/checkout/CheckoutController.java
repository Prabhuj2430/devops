package com.store.checkout;

import com.store.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class CheckoutController {
    private final CheckoutService checkoutService;

    public CheckoutController(CheckoutService checkoutService) {
        this.checkoutService = checkoutService;
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    public CheckoutService.OrderSummary checkout(
            @Valid @RequestBody CheckoutRequest body,
            @RequestHeader("Authorization") String authorization,
            HttpServletRequest request) {
        return checkoutService.checkout(email(request), body.paymentMethod(), authorization);
    }

    @GetMapping("/orders")
    public java.util.List<CheckoutService.OrderSummary> orders(HttpServletRequest request) {
        return checkoutService.getOrders(email(request));
    }

    @GetMapping("/orders/{orderId}")
    public CheckoutService.OrderDetails order(
            @PathVariable("orderId") long orderId, HttpServletRequest request) {
        return checkoutService.getOrder(email(request), orderId);
    }

    private String email(HttpServletRequest request) {
        Object principal = request.getAttribute(JwtAuthenticationFilter.EMAIL_ATTRIBUTE);
        if (!(principal instanceof String email) || email.isBlank()) {
            throw new IllegalStateException("Authenticated email is missing");
        }
        return email;
    }

    public record CheckoutRequest(@NotNull CheckoutService.PaymentMethod paymentMethod) {
    }
}
