package com.eventflow.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Single envelope for every order lifecycle event exchanged over Kafka. The
 * {@code eventId} is generated once when the event is written to the outbox so
 * retries/replays carry the same id and consumers can de-duplicate.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderEvent(
        UUID eventId,
        EventType eventType,
        UUID orderId,
        String orderNumber,
        UUID userId,
        List<OrderLine> items,
        BigDecimal totalAmount,
        String currency,
        String reason,
        Instant occurredAt
) {
    public static OrderEvent of(EventType eventType, UUID orderId, String orderNumber, UUID userId,
                                List<OrderLine> items, BigDecimal totalAmount, String currency, String reason) {
        return new OrderEvent(UUID.randomUUID(), eventType, orderId, orderNumber, userId,
                items == null ? List.of() : List.copyOf(items), totalAmount, currency, reason, Instant.now());
    }
}
