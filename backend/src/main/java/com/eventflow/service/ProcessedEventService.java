package com.eventflow.service;

import com.eventflow.domain.ProcessedEvent;
import com.eventflow.repository.ProcessedEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Inbox-style consumer de-duplication: a (eventId, consumer) pair is recorded
 * in the same transaction as the work done for the event, so Kafka redelivery
 * of an already-applied event is a no-op.
 */
@Service
public class ProcessedEventService {

    private final ProcessedEventRepository processedEventRepository;

    public ProcessedEventService(ProcessedEventRepository processedEventRepository) {
        this.processedEventRepository = processedEventRepository;
    }

    @Transactional(readOnly = true)
    public boolean isProcessed(UUID eventId, String consumer) {
        return processedEventRepository.existsByEventIdAndConsumer(eventId, consumer);
    }

    @Transactional
    public void markProcessed(UUID eventId, String consumer) {
        ProcessedEvent processed = new ProcessedEvent();
        processed.setEventId(eventId);
        processed.setConsumer(consumer);
        processedEventRepository.save(processed);
    }
}
