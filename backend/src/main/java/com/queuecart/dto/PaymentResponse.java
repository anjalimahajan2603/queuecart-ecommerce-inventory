package com.queuecart.dto;

import com.queuecart.domain.Payment;
import com.queuecart.domain.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        PaymentStatus status,
        BigDecimal amount,
        String currency,
        String providerReference,
        String failureReason,
        Instant createdAt,
        Instant updatedAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getStatus(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getProviderReference(),
                payment.getFailureReason(),
                payment.getCreatedAt(),
                payment.getUpdatedAt());
    }
}
