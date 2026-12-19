package com.queuecart.messaging;

import com.queuecart.events.EventType;
import com.queuecart.events.OrderEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EventParser {

    private static final Logger log = LoggerFactory.getLogger(EventParser.class);

    private final ObjectMapper objectMapper;

    public EventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Parses a Kafka payload into an {@link OrderEvent}. Malformed payloads
     * throw (so they are retried and eventually dead-lettered). Events whose
     * type does not match {@code expected} return {@code null} and are skipped.
     */
    public OrderEvent parse(String payload, EventType expected) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("Empty event payload");
        }
        OrderEvent event;
        try {
            event = objectMapper.readValue(payload, OrderEvent.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Malformed order event payload: " + ex.getOriginalMessage(), ex);
        }
        if (event.eventId() == null || event.orderId() == null) {
            throw new IllegalArgumentException("Order event is missing eventId or orderId");
        }
        if (event.eventType() != expected) {
            log.warn("Skipping event {} of unexpected type {} (expected {})", event.eventId(), event.eventType(), expected);
            return null;
        }
        return event;
    }
}
