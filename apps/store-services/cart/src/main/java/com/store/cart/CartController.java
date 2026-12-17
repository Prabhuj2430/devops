package com.store.cart;

import com.store.security.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartService.CartResponse getCart(HttpServletRequest request) {
        return cartService.getCart(email(request));
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addItem(@Valid @RequestBody AddItemRequest body, HttpServletRequest request) {
        cartService.addItem(email(request), body.productId(), body.quantity());
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@PathVariable("productId") long productId, HttpServletRequest request) {
        cartService.removeItem(email(request), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(HttpServletRequest request) {
        cartService.clear(email(request));
    }

    private String email(HttpServletRequest request) {
        Object principal = request.getAttribute(JwtAuthenticationFilter.EMAIL_ATTRIBUTE);
        if (!(principal instanceof String email) || email.isBlank()) {
            throw new IllegalStateException("Authenticated email is missing");
        }
        return email;
    }

    public record AddItemRequest(@NotNull @Positive Long productId, @NotNull @Positive Integer quantity) {
    }
}
