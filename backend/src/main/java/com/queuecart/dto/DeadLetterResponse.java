package com.queuecart.dto;

import com.queuecart.domain.DeadLetterEvent;

import java.time.Instant;
import java.util.UUID;

public record DeadLetterResponse(
        UUID id,
        String topic,
        String messageKey,
        String payload,
        String errorMessage,
        String consumerGroup,
        String originalTopic,
        Instant receivedAt
) {
    public static DeadLetterResponse from(DeadLetterEvent event) {
        return new DeadLetterResponse(
                event.getId(),
                event.getTopic(),
                event.getMessageKey(),
                event.getPayload(),
                event.getErrorMessage(),
                event.getConsumerGroup(),
                event.getOriginalTopic(),
                event.getReceivedAt());
    }
}
