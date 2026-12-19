package com.queuecart.dto;

import com.queuecart.domain.OrderStatus;
import com.queuecart.domain.OrderStatusHistory;

import java.time.Instant;

public record OrderHistoryResponse(
        OrderStatus fromStatus,
        OrderStatus toStatus,
        String reason,
        Instant createdAt
) {
    public static OrderHistoryResponse from(OrderStatusHistory history) {
        return new OrderHistoryResponse(history.getFromStatus(), history.getToStatus(), history.getReason(), history.getCreatedAt());
    }
}
