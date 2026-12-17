package com.eventflow.messaging;

import com.eventflow.domain.DeadLetterEvent;
import com.eventflow.events.Topics;
import com.eventflow.repository.DeadLetterEventRepository;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Persists records that exhausted their retries in the main consumers so the
 * failure is visible to admins at {@code GET /api/admin/dead-letters}.
 */
@Component
public class DeadLetterConsumer {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterConsumer.class);
    public static final String GROUP_ID = "eventflow-dead-letter";

    private final DeadLetterEventRepository deadLetterEventRepository;

    public DeadLetterConsumer(DeadLetterEventRepository deadLetterEventRepository) {
        this.deadLetterEventRepository = deadLetterEventRepository;
    }

    @KafkaListener(topics = Topics.ORDER_DEAD_LETTER, groupId = GROUP_ID, containerFactory = "deadLetterContainerFactory")
    public void onDeadLetter(ConsumerRecord<String, String> record) {
        DeadLetterEvent deadLetter = new DeadLetterEvent();
        deadLetter.setTopic(record.topic());
        deadLetter.setMessageKey(truncate(record.key(), 200));
        deadLetter.setPayload(truncate(record.value(), 10_000));
        deadLetter.setErrorMessage(truncate(header(record, "kafka_dlt-exception-message"), 2000));
        deadLetter.setConsumerGroup(truncate(header(record, "kafka_dlt-original-consumer-group"), 120));
        deadLetter.setOriginalTopic(truncate(header(record, "kafka_dlt-original-topic"), 150));
        deadLetterEventRepository.save(deadLetter);
        log.error("Dead-lettered record from topic {} key={}: {}",
                deadLetter.getOriginalTopic(), record.key(), deadLetter.getErrorMessage());
    }

    private static String header(ConsumerRecord<String, String> record, String name) {
        Header header = record.headers().lastHeader(name);
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
