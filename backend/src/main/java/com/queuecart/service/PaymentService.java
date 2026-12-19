package com.queuecart.service;

import com.queuecart.config.AppProperties;
import com.queuecart.domain.Order;
import com.queuecart.domain.Payment;
import com.queuecart.domain.PaymentStatus;
import com.queuecart.exception.NotFoundException;
import com.queuecart.repository.OrderRepository;
import com.queuecart.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulated payment gateway. Deterministic when {@code PAYMENT_SUCCESS_RATE=1.0}
 * and {@code PAYMENT_MAX_AMOUNT=0}; configure those to exercise failure and
 * compensation flows. No real money or card data is involved.
 */
@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderRepository orderRepository;
    private final AppProperties properties;

    public PaymentService(PaymentRepository paymentRepository, OrderRepository orderRepository,
                          AppProperties properties) {
        this.paymentRepository = paymentRepository;
        this.orderRepository = orderRepository;
        this.properties = properties;
    }

    @Transactional
    public PaymentOutcome process(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: " + orderId));

        Payment payment = paymentRepository.findByOrderId(orderId).orElse(null);
        if (payment != null && payment.getStatus() == PaymentStatus.PAID) {
            return new PaymentOutcome(true, payment.getProviderReference(), null);
        }
        if (payment != null && payment.getStatus() == PaymentStatus.FAILED) {
            return new PaymentOutcome(false, null, payment.getFailureReason());
        }
        if (payment == null) {
            payment = new Payment();
            payment.setOrder(order);
            payment.setAmount(order.getTotalAmount());
            payment.setCurrency(order.getCurrency());
            payment.setStatus(PaymentStatus.PROCESSING);
            paymentRepository.save(payment);
        }

        PaymentOutcome outcome = simulate(order);
        if (outcome.approved()) {
            payment.setStatus(PaymentStatus.PAID);
            payment.setProviderReference(outcome.reference());
            payment.setFailureReason(null);
        } else {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailureReason(outcome.reason());
        }
        paymentRepository.save(payment);
        return outcome;
    }

    private PaymentOutcome simulate(Order order) {
        AppProperties.Payment config = properties.payment();
        BigDecimal total = order.getTotalAmount();

        if (config != null && config.maxAmount() != null
                && config.maxAmount().compareTo(BigDecimal.ZERO) > 0
                && total.compareTo(config.maxAmount()) > 0) {
            return new PaymentOutcome(false, null,
                    "Amount " + total + " exceeds the simulated provider limit of " + config.maxAmount());
        }

        double successRate = config == null ? 1.0 : config.successRate();
        if (successRate < 1.0) {
            double roll = ThreadLocalRandom.current().nextDouble();
            if (roll >= Math.max(0.0, successRate)) {
                return new PaymentOutcome(false, null, "Payment declined by simulated provider");
            }
        }

        String reference = "PAY-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase(Locale.ROOT);
        return new PaymentOutcome(true, reference, null);
    }

    public record PaymentOutcome(boolean approved, String reference, String reason) {
    }
}
