package com.queuecart.events;

import java.util.List;

public final class Topics {

    public static final String ORDER_CREATED = "order.created";
    public static final String INVENTORY_RESERVED = "inventory.reserved";
    public static final String INVENTORY_REJECTED = "inventory.rejected";
    public static final String PAYMENT_COMPLETED = "payment.completed";
    public static final String PAYMENT_FAILED = "payment.failed";
    public static final String ORDER_CANCELLED = "order.cancelled";
    public static final String ORDER_DEAD_LETTER = "order.dead-letter";

    public static final List<String> ALL = List.of(
            ORDER_CREATED,
            INVENTORY_RESERVED,
            INVENTORY_REJECTED,
            PAYMENT_COMPLETED,
            PAYMENT_FAILED,
            ORDER_CANCELLED,
            ORDER_DEAD_LETTER);

    private Topics() {
    }
}
