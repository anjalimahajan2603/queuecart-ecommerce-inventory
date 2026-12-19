package com.queuecart.web;

import com.queuecart.dto.AddToCartRequest;
import com.queuecart.dto.CartResponse;
import com.queuecart.dto.UpdateCartItemRequest;
import com.queuecart.security.AuthUser;
import com.queuecart.service.CartService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    public CartResponse getCart(@AuthenticationPrincipal AuthUser principal) {
        return cartService.getCart(principal.id());
    }

    @PostMapping("/items")
    public CartResponse addItem(@AuthenticationPrincipal AuthUser principal,
                                @Valid @RequestBody AddToCartRequest request) {
        return cartService.addItem(principal.id(), request);
    }

    @PatchMapping("/items/{itemId}")
    public CartResponse updateItem(@AuthenticationPrincipal AuthUser principal,
                                   @PathVariable UUID itemId,
                                   @Valid @RequestBody UpdateCartItemRequest request) {
        return cartService.updateItem(principal.id(), itemId, request.quantity());
    }

    @DeleteMapping("/items/{itemId}")
    public CartResponse removeItem(@AuthenticationPrincipal AuthUser principal, @PathVariable UUID itemId) {
        return cartService.removeItem(principal.id(), itemId);
    }

    @DeleteMapping
    public CartResponse clear(@AuthenticationPrincipal AuthUser principal) {
        return cartService.clear(principal.id());
    }
}
