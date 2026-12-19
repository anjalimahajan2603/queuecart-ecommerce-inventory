package com.queuecart.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        Jwt jwt,
        Cors cors,
        Admin admin,
        Kafka kafka,
        Payment payment
) {
    public record Jwt(String secret, long expirationMs) {
    }

    public record Cors(List<String> allowedOrigins) {
    }

    public record Admin(String email, String password) {
    }

    public record Kafka(
            int topicPartitions,
            int topicReplicas,
            long outboxPollIntervalMs,
            int outboxBatchSize,
            long consumerRetryIntervalMs,
            int consumerRetryAttempts
    ) {
    }

    public record Payment(double successRate, BigDecimal maxAmount) {
    }
}
