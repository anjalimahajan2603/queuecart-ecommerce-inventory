package com.queuecart.messaging;

import com.queuecart.domain.OrderStatus;
import com.queuecart.events.EventType;
import com.queuecart.events.OrderEvent;
import com.queuecart.events.Topics;
import com.queuecart.service.OrderStateService;
import com.queuecart.service.OutboxService;
import com.queuecart.service.PaymentService;
import com.queuecart.service.ProcessedEventService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Payment saga participant: consumes {@code inventory.reserved}, runs the
 * simulated payment and emits {@code payment.completed} or
 * {@code payment.failed}. A declined payment is a normal business outcome and
 * is therefore not retried or dead-lettered.
 */
@Component
public class PaymentConsumer {

    private static final Logger log = LoggerFactory.getLogger(PaymentConsumer.class);
    public static final String GROUP_ID = "queuecart-payment";
    static final String CONSUMER = "payment-process";

    private final EventParser eventParser;
    private final TransactionTemplate transactionTemplate;
    private final ProcessedEventService processedEventService;
    private final PaymentService paymentService;
    private final OrderStateService orderStateService;
    private final OutboxService outboxService;

    public PaymentConsumer(EventParser eventParser,
                           TransactionTemplate transactionTemplate,
                           ProcessedEventService processedEventService,
                           PaymentService paymentService,
                           OrderStateService orderStateService,
                           OutboxService outboxService) {
        this.eventParser = eventParser;
        this.transactionTemplate = transactionTemplate;
        this.processedEventService = processedEventService;
        this.paymentService = paymentService;
        this.orderStateService = orderStateService;
        this.outboxService = outboxService;
    }

    @KafkaListener(topics = Topics.INVENTORY_RESERVED, groupId = GROUP_ID)
    public void onInventoryReserved(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.INVENTORY_RESERVED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER)) {
            log.info("Skipping duplicate INVENTORY_RESERVED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }

        transactionTemplate.executeWithoutResult(status -> {
            orderStateService.transitionLenient(event.orderId(), OrderStatus.PAYMENT_PROCESSING, "Payment processing started");
            PaymentService.PaymentOutcome outcome = paymentService.process(event.orderId());
            processedEventService.markProcessed(event.eventId(), CONSUMER);

            if (outcome.approved()) {
                outboxService.recordOrderEvent(Topics.PAYMENT_COMPLETED, OrderEvent.of(
                        EventType.PAYMENT_COMPLETED, event.orderId(), event.orderNumber(), event.userId(),
                        event.items(), event.totalAmount(), event.currency(),
                        "Payment " + outcome.reference() + " approved"));
                log.info("Payment approved for order {} ({})", event.orderNumber(), outcome.reference());
            } else {
                outboxService.recordOrderEvent(Topics.PAYMENT_FAILED, OrderEvent.of(
                        EventType.PAYMENT_FAILED, event.orderId(), event.orderNumber(), event.userId(),
                        event.items(), event.totalAmount(), event.currency(), outcome.reason()));
                log.warn("Payment declined for order {}: {}", event.orderNumber(), outcome.reason());
            }
        });
    }
}
