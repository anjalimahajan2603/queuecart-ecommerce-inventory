package com.queuecart.service;

import com.queuecart.domain.OutboxEvent;
import com.queuecart.domain.OutboxStatus;
import com.queuecart.events.OrderEvent;
import com.queuecart.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional outbox writer. Events are inserted in the same database
 * transaction as the state change that produced them; {@code OutboxPublisher}
 * relays them to Kafka afterwards.
 */
@Service
public class OutboxService {

    private static final String AGGREGATE_ORDER = "ORDER";

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public OutboxService(OutboxEventRepository outboxEventRepository, ObjectMapper objectMapper) {
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordOrderEvent(String topic, OrderEvent event) {
        OutboxEvent outbox = new OutboxEvent();
        outbox.setAggregateType(AGGREGATE_ORDER);
        outbox.setAggregateId(event.orderId());
        outbox.setEventType(event.eventType().name());
        outbox.setTopic(topic);
        outbox.setPayload(serialize(event));
        outbox.setStatus(OutboxStatus.PENDING);
        outbox.setAttempts(0);
        outboxEventRepository.save(outbox);
    }

    private String serialize(OrderEvent event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize outbox event", ex);
        }
    }
}
