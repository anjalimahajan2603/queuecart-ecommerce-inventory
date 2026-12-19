package com.queuecart.service;

import com.queuecart.domain.OrderStatus;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Allowed order lifecycle transitions. Pure and side-effect free so the rules
 * are easy to unit test.
 *
 * <pre>
 * CREATED ──► INVENTORY_RESERVED ──► PAYMENT_PROCESSING ──► CONFIRMED ──► SHIPPED ──► DELIVERED
 *    │                 │                      │
 *    │                 │                      ├──► PAYMENT_FAILED ──► CANCELLED
 *    ▼                 ▼                      ▼
 * CANCELLED         CANCELLED              CANCELLED
 * </pre>
 */
public final class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED.put(OrderStatus.CREATED, EnumSet.of(OrderStatus.INVENTORY_RESERVED, OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.INVENTORY_RESERVED, EnumSet.of(OrderStatus.PAYMENT_PROCESSING, OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.PAYMENT_PROCESSING, EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.PAYMENT_FAILED, OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.PAYMENT_FAILED, EnumSet.of(OrderStatus.CANCELLED));
        ALLOWED.put(OrderStatus.CONFIRMED, EnumSet.of(OrderStatus.SHIPPED));
        ALLOWED.put(OrderStatus.SHIPPED, EnumSet.of(OrderStatus.DELIVERED));
        ALLOWED.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
        ALLOWED.put(OrderStatus.DELIVERED, EnumSet.noneOf(OrderStatus.class));
    }

    private OrderStateMachine() {
    }

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public static boolean isTerminal(OrderStatus status) {
        return status == OrderStatus.CANCELLED || status == OrderStatus.DELIVERED;
    }

    /**
     * Statuses from which a customer may still cancel their own order.
     */
    public static boolean isCustomerCancellable(OrderStatus status) {
        return status == OrderStatus.CREATED || status == OrderStatus.INVENTORY_RESERVED;
    }
}
