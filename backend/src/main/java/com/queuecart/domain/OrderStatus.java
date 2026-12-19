package com.queuecart.domain;

public enum OrderStatus {
    CREATED,
    INVENTORY_RESERVED,
    PAYMENT_PROCESSING,
    CONFIRMED,
    PAYMENT_FAILED,
    CANCELLED,
    SHIPPED,
    DELIVERED
}
