package com.queuecart.service;

import com.queuecart.domain.OrderStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStateMachineTest {

    @Test
    void happyPathTransitionsAreAllowed() {
        assertTrue(OrderStateMachine.canTransition(OrderStatus.CREATED, OrderStatus.INVENTORY_RESERVED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.INVENTORY_RESERVED, OrderStatus.PAYMENT_PROCESSING));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.PAYMENT_PROCESSING, OrderStatus.CONFIRMED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.CONFIRMED, OrderStatus.SHIPPED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.SHIPPED, OrderStatus.DELIVERED));
    }

    @Test
    void failurePathsAreAllowed() {
        assertTrue(OrderStateMachine.canTransition(OrderStatus.CREATED, OrderStatus.CANCELLED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.INVENTORY_RESERVED, OrderStatus.CANCELLED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.PAYMENT_PROCESSING, OrderStatus.PAYMENT_FAILED));
        assertTrue(OrderStateMachine.canTransition(OrderStatus.PAYMENT_FAILED, OrderStatus.CANCELLED));
    }

    @Test
    void skippingStepsIsRejected() {
        assertFalse(OrderStateMachine.canTransition(OrderStatus.CREATED, OrderStatus.CONFIRMED));
        assertFalse(OrderStateMachine.canTransition(OrderStatus.CREATED, OrderStatus.PAYMENT_PROCESSING));
        assertFalse(OrderStateMachine.canTransition(OrderStatus.CONFIRMED, OrderStatus.CANCELLED));
        assertFalse(OrderStateMachine.canTransition(OrderStatus.SHIPPED, OrderStatus.CANCELLED));
        assertFalse(OrderStateMachine.canTransition(OrderStatus.PAYMENT_FAILED, OrderStatus.CONFIRMED));
    }

    @Test
    void terminalStatesHaveNoOutgoingTransitions() {
        for (OrderStatus target : OrderStatus.values()) {
            assertFalse(OrderStateMachine.canTransition(OrderStatus.CANCELLED, target));
            assertFalse(OrderStateMachine.canTransition(OrderStatus.DELIVERED, target));
        }
        assertTrue(OrderStateMachine.isTerminal(OrderStatus.CANCELLED));
        assertTrue(OrderStateMachine.isTerminal(OrderStatus.DELIVERED));
        assertFalse(OrderStateMachine.isTerminal(OrderStatus.CONFIRMED));
    }

    @Test
    void onlyEarlyStatusesAreCustomerCancellable() {
        assertTrue(OrderStateMachine.isCustomerCancellable(OrderStatus.CREATED));
        assertTrue(OrderStateMachine.isCustomerCancellable(OrderStatus.INVENTORY_RESERVED));
        assertFalse(OrderStateMachine.isCustomerCancellable(OrderStatus.PAYMENT_PROCESSING));
        assertFalse(OrderStateMachine.isCustomerCancellable(OrderStatus.CONFIRMED));
        assertFalse(OrderStateMachine.isCustomerCancellable(OrderStatus.SHIPPED));
    }

    @Test
    void nullsAreNotTransitionable() {
        assertFalse(OrderStateMachine.canTransition(null, OrderStatus.CREATED));
        assertFalse(OrderStateMachine.canTransition(OrderStatus.CREATED, null));
    }
}
