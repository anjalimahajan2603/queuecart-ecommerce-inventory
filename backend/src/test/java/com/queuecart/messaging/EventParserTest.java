package com.queuecart.messaging;

import com.queuecart.events.EventType;
import com.queuecart.events.OrderEvent;
import com.queuecart.events.OrderLine;
import com.queuecart.events.Topics;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventParserTest {

    private ObjectMapper objectMapper;
    private EventParser eventParser;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper()
                .registerModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        eventParser = new EventParser(objectMapper);
    }

    @Test
    void roundTripsAnOrderEvent() throws Exception {
        OrderLine line = new OrderLine(UUID.randomUUID(), "SKU-KEYB-001", "Keyboard", 2, new BigDecimal("129.00"));
        OrderEvent original = OrderEvent.of(EventType.ORDER_CREATED, UUID.randomUUID(), "ORD-20260101-ABCDEF12",
                UUID.randomUUID(), List.of(line), new BigDecimal("258.00"), "USD", null);

        String payload = objectMapper.writeValueAsString(original);
        OrderEvent parsed = eventParser.parse(payload, EventType.ORDER_CREATED);

        assertNotNull(parsed);
        assertEquals(original.eventId(), parsed.eventId());
        assertEquals(original.orderId(), parsed.orderId());
        assertEquals(original.orderNumber(), parsed.orderNumber());
        assertEquals(original.totalAmount(), parsed.totalAmount());
        assertEquals(1, parsed.items().size());
        assertEquals(line.sku(), parsed.items().get(0).sku());
    }

    @Test
    void skipsEventsOfAnotherType() throws Exception {
        OrderEvent event = OrderEvent.of(EventType.PAYMENT_COMPLETED, UUID.randomUUID(), "ORD-1",
                UUID.randomUUID(), List.of(), BigDecimal.TEN, "USD", null);
        String payload = objectMapper.writeValueAsString(event);

        assertNull(eventParser.parse(payload, EventType.PAYMENT_FAILED));
    }

    @Test
    void rejectsMalformedOrIncompletePayloads() {
        assertThrows(IllegalArgumentException.class, () -> eventParser.parse("{not-json", EventType.ORDER_CREATED));
        assertThrows(IllegalArgumentException.class, () -> eventParser.parse("  ", EventType.ORDER_CREATED));
        assertThrows(IllegalArgumentException.class,
                () -> eventParser.parse("{\"eventType\":\"ORDER_CREATED\"}", EventType.ORDER_CREATED));
    }

    @Test
    void allTopicsAreDeclared() {
        assertEquals(7, Topics.ALL.size());
        assertEquals("order.dead-letter", Topics.ORDER_DEAD_LETTER);
    }
}
