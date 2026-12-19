package com.queuecart.exception;

/**
 * Raised by the inventory domain when stock cannot be reserved for an order.
 * Handled inside the consumer (not by the web layer): it results in an
 * INVENTORY_REJECTED event rather than a retry/dead-letter.
 */
public class InventoryRejectedException extends RuntimeException {

    public InventoryRejectedException(String message) {
        super(message);
    }
}
