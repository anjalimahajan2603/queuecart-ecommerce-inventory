package com.eventflow.config;

import com.eventflow.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
@EnableKafka
public class KafkaConfig {

    @Bean
    public NewTopic orderCreatedTopic(AppProperties properties) {
        return topic(Topics.ORDER_CREATED, properties);
    }

    @Bean
    public NewTopic inventoryReservedTopic(AppProperties properties) {
        return topic(Topics.INVENTORY_RESERVED, properties);
    }

    @Bean
    public NewTopic inventoryRejectedTopic(AppProperties properties) {
        return topic(Topics.INVENTORY_REJECTED, properties);
    }

    @Bean
    public NewTopic paymentCompletedTopic(AppProperties properties) {
        return topic(Topics.PAYMENT_COMPLETED, properties);
    }

    @Bean
    public NewTopic paymentFailedTopic(AppProperties properties) {
        return topic(Topics.PAYMENT_FAILED, properties);
    }

    @Bean
    public NewTopic orderCancelledTopic(AppProperties properties) {
        return topic(Topics.ORDER_CANCELLED, properties);
    }

    @Bean
    public NewTopic orderDeadLetterTopic(AppProperties properties) {
        return topic(Topics.ORDER_DEAD_LETTER, properties);
    }

    /**
     * Retries a failing listener record a few times, then publishes it to
     * {@code order.dead-letter} so the original record is not lost and the
     * consumer group can move on.
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate, AppProperties properties) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
                kafkaTemplate,
                (ConsumerRecord<?, ?> record, Exception ex) -> new TopicPartition(Topics.ORDER_DEAD_LETTER, -1));
        AppProperties.Kafka kafka = properties.kafka();
        long interval = kafka == null ? 1000L : Math.max(100L, kafka.consumerRetryIntervalMs());
        long attempts = kafka == null ? 3L : Math.max(0, kafka.consumerRetryAttempts());
        return new DefaultErrorHandler(recoverer, new FixedBackOff(interval, attempts));
    }

    /**
     * The dead-letter consumer uses its own container factory without a
     * dead-letter recoverer, so a poison message cannot bounce between the
     * dead-letter topic and itself forever.
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> deadLetterContainerFactory(
            ConsumerFactory<String, String> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(new DefaultErrorHandler(new FixedBackOff(500L, 1L)));
        return factory;
    }

    private static NewTopic topic(String name, AppProperties properties) {
        AppProperties.Kafka kafka = properties.kafka();
        int partitions = kafka == null ? 3 : Math.max(1, kafka.topicPartitions());
        short replicas = (short) (kafka == null ? 1 : Math.max(1, kafka.topicReplicas()));
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
