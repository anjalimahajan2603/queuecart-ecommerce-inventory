package com.eventflow.dto;

import com.eventflow.domain.Order;
import com.eventflow.domain.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderDetailResponse(
        UUID id,
        String orderNumber,
        OrderStatus status,
        BigDecimal totalAmount,
        String currency,
        String shippingAddress,
        String cancelReason,
        String customerName,
        String customerEmail,
        Instant createdAt,
        Instant updatedAt,
        List<OrderLineResponse> items,
        List<OrderHistoryResponse> history,
        PaymentResponse payment
) {
}
