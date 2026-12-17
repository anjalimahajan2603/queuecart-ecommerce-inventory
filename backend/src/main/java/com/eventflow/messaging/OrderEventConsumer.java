package com.eventflow.messaging;

import com.eventflow.domain.Order;
import com.eventflow.domain.OrderStatus;
import com.eventflow.events.EventType;
import com.eventflow.events.OrderEvent;
import com.eventflow.events.Topics;
import com.eventflow.service.OrderService;
import com.eventflow.service.OrderStateService;
import com.eventflow.service.ProcessedEventService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Order saga participant: applies the terminal outcome of the other services.
 *
 * <ul>
 *   <li>{@code payment.completed} → order CONFIRMED</li>
 *   <li>{@code payment.failed} → order CANCELLED and {@code order.cancelled} emitted</li>
 *   <li>{@code inventory.rejected} → order CANCELLED and {@code order.cancelled} emitted</li>
 * </ul>
 */
@Component
public class OrderEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(OrderEventConsumer.class);
    public static final String GROUP_ID = "eventflow-orders";
    static final String CONSUMER_PAYMENT_COMPLETED = "order-payment-completed";
    static final String CONSUMER_PAYMENT_FAILED = "order-payment-failed";
    static final String CONSUMER_INVENTORY_REJECTED = "order-inventory-rejected";

    private final EventParser eventParser;
    private final TransactionTemplate transactionTemplate;
    private final ProcessedEventService processedEventService;
    private final OrderStateService orderStateService;
    private final OrderService orderService;

    public OrderEventConsumer(EventParser eventParser,
                              TransactionTemplate transactionTemplate,
                              ProcessedEventService processedEventService,
                              OrderStateService orderStateService,
                              OrderService orderService) {
        this.eventParser = eventParser;
        this.transactionTemplate = transactionTemplate;
        this.processedEventService = processedEventService;
        this.orderStateService = orderStateService;
        this.orderService = orderService;
    }

    @KafkaListener(topics = Topics.PAYMENT_COMPLETED, groupId = GROUP_ID)
    public void onPaymentCompleted(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.PAYMENT_COMPLETED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER_PAYMENT_COMPLETED)) {
            log.info("Skipping duplicate PAYMENT_COMPLETED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }
        transactionTemplate.executeWithoutResult(status -> {
            orderStateService.transitionLenient(event.orderId(), OrderStatus.CONFIRMED,
                    event.reason() == null ? "Payment received" : event.reason());
            processedEventService.markProcessed(event.eventId(), CONSUMER_PAYMENT_COMPLETED);
        });
        log.info("Order {} confirmed after payment", event.orderNumber());
    }

    @KafkaListener(topics = Topics.PAYMENT_FAILED, groupId = GROUP_ID)
    public void onPaymentFailed(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.PAYMENT_FAILED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER_PAYMENT_FAILED)) {
            log.info("Skipping duplicate PAYMENT_FAILED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }
        String reason = event.reason() == null ? "Payment failed" : event.reason();
        transactionTemplate.executeWithoutResult(status -> {
            Order order = orderStateService.cancel(event.orderId(), reason);
            orderService.publishOrderCancelled(order, reason);
            processedEventService.markProcessed(event.eventId(), CONSUMER_PAYMENT_FAILED);
        });
        log.info("Order {} cancelled after payment failure: {}", event.orderNumber(), reason);
    }

    @KafkaListener(topics = Topics.INVENTORY_REJECTED, groupId = GROUP_ID)
    public void onInventoryRejected(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.INVENTORY_REJECTED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER_INVENTORY_REJECTED)) {
            log.info("Skipping duplicate INVENTORY_REJECTED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }
        String reason = event.reason() == null ? "Inventory unavailable" : event.reason();
        transactionTemplate.executeWithoutResult(status -> {
            Order order = orderStateService.cancel(event.orderId(), reason);
            orderService.publishOrderCancelled(order, reason);
            processedEventService.markProcessed(event.eventId(), CONSUMER_INVENTORY_REJECTED);
        });
        log.info("Order {} cancelled after inventory rejection: {}", event.orderNumber(), reason);
    }
}
