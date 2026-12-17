package com.eventflow.service;

import com.eventflow.domain.Order;
import com.eventflow.domain.OrderStatus;
import com.eventflow.domain.OrderStatusHistory;
import com.eventflow.exception.ConflictException;
import com.eventflow.exception.NotFoundException;
import com.eventflow.repository.OrderRepository;
import com.eventflow.repository.OrderStatusHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class OrderStateService {

    private static final Logger log = LoggerFactory.getLogger(OrderStateService.class);

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;

    public OrderStateService(OrderRepository orderRepository, OrderStatusHistoryRepository historyRepository) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
    }

    /**
     * Consumer-facing transition: idempotent when the order is already in the
     * target status, and a logged no-op when the transition is not allowed
     * (e.g. an out-of-order duplicate event).
     */
    @Transactional
    public Order transitionLenient(UUID orderId, OrderStatus target, String reason) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: " + orderId));
        if (order.getStatus() == target) {
            return order;
        }
        if (!OrderStateMachine.canTransition(order.getStatus(), target)) {
            log.warn("Ignoring invalid transition {} -> {} for order {}", order.getStatus(), target, orderId);
            return order;
        }
        apply(order, target, reason);
        return order;
    }

    /**
     * Admin-facing transition: rejects invalid moves with HTTP 409.
     */
    @Transactional
    public Order transitionStrict(UUID orderId, OrderStatus target, String reason) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: " + orderId));
        if (order.getStatus() == target) {
            return order;
        }
        if (!OrderStateMachine.canTransition(order.getStatus(), target)) {
            throw new ConflictException("Cannot change order status from " + order.getStatus() + " to " + target);
        }
        apply(order, target, reason);
        return order;
    }

    /**
     * Cancels an order from any non-shipped state. Payment-processing orders go
     * through PAYMENT_FAILED first so the history reflects why the order ended.
     */
    @Transactional
    public Order cancel(UUID orderId, String reason) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found: " + orderId));
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return order;
        }
        OrderStatus current = order.getStatus();
        if (!OrderStateMachine.canTransition(current, OrderStatus.CANCELLED)
                && !OrderStateMachine.canTransition(current, OrderStatus.PAYMENT_FAILED)) {
            log.warn("Ignoring cancel request for order {} in status {}", orderId, current);
            return order;
        }
        if (current == OrderStatus.PAYMENT_PROCESSING) {
            apply(order, OrderStatus.PAYMENT_FAILED, reason);
        }
        if (OrderStateMachine.canTransition(order.getStatus(), OrderStatus.CANCELLED)) {
            apply(order, OrderStatus.CANCELLED, reason);
        }
        if (order.getCancelReason() == null) {
            order.setCancelReason(truncate(reason, 500));
            orderRepository.save(order);
        }
        return order;
    }

    private void apply(Order order, OrderStatus target, String reason) {
        OrderStatus from = order.getStatus();
        order.setStatus(target);
        orderRepository.save(order);

        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(order);
        history.setFromStatus(from);
        history.setToStatus(target);
        history.setReason(truncate(reason, 500));
        historyRepository.save(history);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
