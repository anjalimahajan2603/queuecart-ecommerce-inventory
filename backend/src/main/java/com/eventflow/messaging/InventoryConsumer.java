package com.eventflow.messaging;

import com.eventflow.domain.OrderStatus;
import com.eventflow.events.EventType;
import com.eventflow.events.OrderEvent;
import com.eventflow.events.Topics;
import com.eventflow.exception.InventoryRejectedException;
import com.eventflow.service.InventoryService;
import com.eventflow.service.OrderStateService;
import com.eventflow.service.OutboxService;
import com.eventflow.service.ProcessedEventService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Inventory saga participant.
 *
 * <ul>
 *   <li>{@code order.created} → try to reserve stock. Success emits
 *       {@code inventory.reserved}; shortage emits {@code inventory.rejected}.</li>
 *   <li>{@code order.cancelled} → release a RESERVED reservation and restore stock.</li>
 * </ul>
 *
 * Every step commits atomically with the inbox marker ({@code processed_events})
 * and the outbox rows written for the next hop of the saga.
 */
@Component
public class InventoryConsumer {

    private static final Logger log = LoggerFactory.getLogger(InventoryConsumer.class);
    public static final String GROUP_ID = "eventflow-inventory";
    static final String CONSUMER_RESERVE = "inventory-reserve";
    static final String CONSUMER_RELEASE = "inventory-release";

    private final EventParser eventParser;
    private final TransactionTemplate transactionTemplate;
    private final ProcessedEventService processedEventService;
    private final InventoryService inventoryService;
    private final OrderStateService orderStateService;
    private final OutboxService outboxService;

    public InventoryConsumer(EventParser eventParser,
                             TransactionTemplate transactionTemplate,
                             ProcessedEventService processedEventService,
                             InventoryService inventoryService,
                             OrderStateService orderStateService,
                             OutboxService outboxService) {
        this.eventParser = eventParser;
        this.transactionTemplate = transactionTemplate;
        this.processedEventService = processedEventService;
        this.inventoryService = inventoryService;
        this.orderStateService = orderStateService;
        this.outboxService = outboxService;
    }

    @KafkaListener(topics = Topics.ORDER_CREATED, groupId = GROUP_ID)
    public void onOrderCreated(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.ORDER_CREATED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER_RESERVE)) {
            log.info("Skipping duplicate ORDER_CREATED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }

        try {
            transactionTemplate.executeWithoutResult(status -> {
                inventoryService.reserve(event.orderId(), event.items());
                processedEventService.markProcessed(event.eventId(), CONSUMER_RESERVE);
                outboxService.recordOrderEvent(Topics.INVENTORY_RESERVED, OrderEvent.of(
                        EventType.INVENTORY_RESERVED, event.orderId(), event.orderNumber(), event.userId(),
                        event.items(), event.totalAmount(), event.currency(), null));
                orderStateService.transitionLenient(event.orderId(), OrderStatus.INVENTORY_RESERVED, "Inventory reserved");
            });
            log.info("Reserved inventory for order {}", event.orderNumber());
        } catch (InventoryRejectedException ex) {
            transactionTemplate.executeWithoutResult(status -> {
                processedEventService.markProcessed(event.eventId(), CONSUMER_RESERVE);
                outboxService.recordOrderEvent(Topics.INVENTORY_REJECTED, OrderEvent.of(
                        EventType.INVENTORY_REJECTED, event.orderId(), event.orderNumber(), event.userId(),
                        event.items(), event.totalAmount(), event.currency(), ex.getMessage()));
            });
            log.warn("Inventory rejected for order {}: {}", event.orderNumber(), ex.getMessage());
        }
    }

    @KafkaListener(topics = Topics.ORDER_CANCELLED, groupId = GROUP_ID)
    public void onOrderCancelled(ConsumerRecord<String, String> record) {
        OrderEvent event = eventParser.parse(record.value(), EventType.ORDER_CANCELLED);
        if (event == null) {
            return;
        }
        if (processedEventService.isProcessed(event.eventId(), CONSUMER_RELEASE)) {
            log.info("Skipping duplicate ORDER_CANCELLED {} for order {}", event.eventId(), event.orderNumber());
            return;
        }
        Boolean released = transactionTemplate.execute(status -> {
            boolean result = inventoryService.release(event.orderId());
            processedEventService.markProcessed(event.eventId(), CONSUMER_RELEASE);
            return result;
        });
        if (Boolean.TRUE.equals(released)) {
            log.info("Released inventory reservation for cancelled order {}; stock restored", event.orderNumber());
        } else {
            log.info("No active reservation to release for cancelled order {}", event.orderNumber());
        }
    }
}
