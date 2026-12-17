package com.eventflow.dto;

import com.eventflow.domain.Order;
import com.eventflow.domain.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderSummaryResponse(
        UUID id,
        String orderNumber,
        OrderStatus status,
        BigDecimal totalAmount,
        String currency,
        int itemCount,
        String cancelReason,
        String customerName,
        String customerEmail,
        Instant createdAt,
        Instant updatedAt
) {
    /**
     * Must be called inside a transaction: reads the lazy {@code items} and
     * {@code user} associations.
     */
    public static OrderSummaryResponse from(Order order) {
        int itemCount = order.getItems().stream().mapToInt(item -> item.getQuantity()).sum();
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getCurrency(),
                itemCount,
                order.getCancelReason(),
                order.getUser().getFullName(),
                order.getUser().getEmail(),
                order.getCreatedAt(),
                order.getUpdatedAt());
    }
}
