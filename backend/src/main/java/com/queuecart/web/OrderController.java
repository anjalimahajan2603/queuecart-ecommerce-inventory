package com.queuecart.web;

import com.queuecart.dto.CheckoutRequest;
import com.queuecart.dto.OrderDetailResponse;
import com.queuecart.dto.OrderSummaryResponse;
import com.queuecart.security.AuthUser;
import com.queuecart.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    public ResponseEntity<OrderDetailResponse> checkout(
            @AuthenticationPrincipal AuthUser principal,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request) {
        OrderService.CheckoutResult result = orderService.checkout(principal.id(), request.shippingAddress(), idempotencyKey);
        if (result.replayed()) {
            return ResponseEntity.ok(result.order());
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(result.order());
    }

    @GetMapping
    public List<OrderSummaryResponse> list(@AuthenticationPrincipal AuthUser principal) {
        return orderService.listForUser(principal.id());
    }

    @GetMapping("/{orderId}")
    public OrderDetailResponse get(@AuthenticationPrincipal AuthUser principal, @PathVariable UUID orderId) {
        return orderService.getForUser(principal.id(), orderId);
    }

    @PostMapping("/{orderId}/cancel")
    public OrderDetailResponse cancel(@AuthenticationPrincipal AuthUser principal, @PathVariable UUID orderId) {
        return orderService.cancel(principal.id(), orderId);
    }
}
