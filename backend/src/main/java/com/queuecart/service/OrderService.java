package com.queuecart.service;

import com.queuecart.domain.CartItem;
import com.queuecart.domain.Order;
import com.queuecart.domain.OrderItem;
import com.queuecart.domain.OrderStatus;
import com.queuecart.domain.OrderStatusHistory;
import com.queuecart.domain.Product;
import com.queuecart.dto.OrderDetailResponse;
import com.queuecart.dto.OrderHistoryResponse;
import com.queuecart.dto.OrderLineResponse;
import com.queuecart.dto.OrderSummaryResponse;
import com.queuecart.dto.PaymentResponse;
import com.queuecart.events.EventType;
import com.queuecart.events.OrderEvent;
import com.queuecart.events.OrderLine;
import com.queuecart.events.Topics;
import com.queuecart.exception.BadRequestException;
import com.queuecart.exception.ConflictException;
import com.queuecart.exception.NotFoundException;
import com.queuecart.exception.UnprocessableEntityException;
import com.queuecart.repository.CartItemRepository;
import com.queuecart.repository.OrderRepository;
import com.queuecart.repository.OrderStatusHistoryRepository;
import com.queuecart.repository.PaymentRepository;
import com.queuecart.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class OrderService {

    private static final DateTimeFormatter ORDER_DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final PaymentRepository paymentRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;
    private final OutboxService outboxService;
    private final OrderStateService orderStateService;

    public OrderService(OrderRepository orderRepository,
                        OrderStatusHistoryRepository historyRepository,
                        PaymentRepository paymentRepository,
                        CartItemRepository cartItemRepository,
                        UserRepository userRepository,
                        OutboxService outboxService,
                        OrderStateService orderStateService) {
        this.orderRepository = orderRepository;
        this.historyRepository = historyRepository;
        this.paymentRepository = paymentRepository;
        this.cartItemRepository = cartItemRepository;
        this.userRepository = userRepository;
        this.outboxService = outboxService;
        this.orderStateService = orderStateService;
    }

    /**
     * Converts the customer's cart into an order and writes an ORDER_CREATED
     * event to the outbox in the same transaction. The {@code Idempotency-Key}
     * makes repeated submissions return the original order with
     * {@code replayed=true} instead of creating duplicates.
     */
    @Transactional
    public CheckoutResult checkout(UUID userId, String shippingAddress, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BadRequestException("Idempotency-Key header is required");
        }
        String key = idempotencyKey.trim();
        if (key.length() > 120) {
            throw new BadRequestException("Idempotency-Key must be at most 120 characters");
        }

        Optional<Order> existing = orderRepository.findByUserIdAndIdempotencyKey(userId, key);
        if (existing.isPresent()) {
            Order order = orderRepository.findWithUserById(existing.get().getId()).orElse(existing.get());
            return new CheckoutResult(toDetail(order), true);
        }

        List<CartItem> cartItems = cartItemRepository.findByUserIdOrderByCreatedAtAsc(userId);
        if (cartItems.isEmpty()) {
            throw new BadRequestException("Your cart is empty");
        }
        for (CartItem item : cartItems) {
            Product product = item.getProduct();
            if (!product.isActive()) {
                throw new UnprocessableEntityException("Product " + product.getName() + " is no longer available");
            }
            if (product.getStockQuantity() < item.getQuantity()) {
                throw new UnprocessableEntityException("Only " + product.getStockQuantity()
                        + " unit(s) of " + product.getName() + " are currently available");
            }
        }

        Order order = new Order();
        order.setOrderNumber(generateOrderNumber());
        order.setUser(userRepository.getReferenceById(userId));
        order.setStatus(OrderStatus.CREATED);
        order.setCurrency("USD");
        order.setShippingAddress(shippingAddress.trim());
        order.setIdempotencyKey(key);

        BigDecimal total = BigDecimal.ZERO;
        List<OrderLine> eventLines = new ArrayList<>();
        for (CartItem item : cartItems) {
            Product product = item.getProduct();
            BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            total = total.add(subtotal);

            OrderItem orderItem = new OrderItem();
            orderItem.setProductId(product.getId());
            orderItem.setSku(product.getSku());
            orderItem.setProductName(product.getName());
            orderItem.setUnitPrice(product.getPrice());
            orderItem.setQuantity(item.getQuantity());
            orderItem.setSubtotal(subtotal);
            order.addItem(orderItem);

            eventLines.add(new OrderLine(product.getId(), product.getSku(), product.getName(),
                    item.getQuantity(), product.getPrice()));
        }
        order.setTotalAmount(total);
        Order saved = orderRepository.save(order);

        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(saved);
        history.setFromStatus(null);
        history.setToStatus(OrderStatus.CREATED);
        history.setReason("Order placed");
        historyRepository.save(history);

        outboxService.recordOrderEvent(Topics.ORDER_CREATED, OrderEvent.of(
                EventType.ORDER_CREATED, saved.getId(), saved.getOrderNumber(), userId,
                eventLines, total, saved.getCurrency(), null));

        cartItemRepository.deleteByUserId(userId);
        return new CheckoutResult(toDetail(saved), false);
    }

    @Transactional
    public OrderDetailResponse cancel(UUID userId, UUID orderId) {
        Order order = orderRepository.findOwnedWithUser(orderId, userId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        if (!OrderStateMachine.isCustomerCancellable(order.getStatus())) {
            throw new ConflictException("Order can no longer be cancelled in status " + order.getStatus());
        }
        Order cancelled = orderStateService.cancel(order.getId(), "Cancelled by customer");
        if (cancelled.getStatus() != OrderStatus.CANCELLED) {
            throw new ConflictException("Order could not be cancelled in status " + cancelled.getStatus());
        }
        publishOrderCancelled(cancelled, "Cancelled by customer");
        return toDetail(cancelled);
    }

    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> listForUser(UUID userId) {
        return orderRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(OrderSummaryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse getForUser(UUID userId, UUID orderId) {
        Order order = orderRepository.findOwnedWithUser(orderId, userId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        return toDetail(order);
    }

    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> listAll() {
        return orderRepository.findAllWithUser().stream()
                .map(OrderSummaryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse getAny(UUID orderId) {
        Order order = orderRepository.findWithUserById(orderId)
                .orElseThrow(() -> new NotFoundException("Order not found"));
        return toDetail(order);
    }

    @Transactional
    public OrderDetailResponse adminUpdateStatus(UUID orderId, String targetStatus) {
        OrderStatus target;
        try {
            target = OrderStatus.valueOf(targetStatus.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException("Unknown order status: " + targetStatus);
        }
        if (target != OrderStatus.SHIPPED && target != OrderStatus.DELIVERED) {
            throw new BadRequestException("Admins can only mark orders as SHIPPED or DELIVERED");
        }
        Order updated = orderStateService.transitionStrict(orderId, target, "Status updated by admin");
        return toDetail(updated);
    }

    /**
     * Publishes ORDER_CANCELLED for an order that is already CANCELLED. Used by
     * the event consumer that cancels orders after inventory rejection or
     * payment failure, so the inventory context releases any reservation.
     *
     * Must be called inside an active transaction.
     */
    public void publishOrderCancelled(Order order, String reason) {
        List<OrderLine> lines = order.getItems().stream()
                .map(item -> new OrderLine(item.getProductId(), item.getSku(), item.getProductName(),
                        item.getQuantity(), item.getUnitPrice()))
                .toList();
        outboxService.recordOrderEvent(Topics.ORDER_CANCELLED, OrderEvent.of(
                EventType.ORDER_CANCELLED, order.getId(), order.getOrderNumber(), order.getUser().getId(),
                lines, order.getTotalAmount(), order.getCurrency(), reason));
    }

    private OrderDetailResponse toDetail(Order order) {
        List<OrderLineResponse> items = order.getItems().stream().map(OrderLineResponse::from).toList();
        List<OrderHistoryResponse> history = historyRepository.findByOrderIdOrderByCreatedAtAsc(order.getId()).stream()
                .map(OrderHistoryResponse::from)
                .toList();
        PaymentResponse payment = paymentRepository.findByOrderId(order.getId())
                .map(PaymentResponse::from)
                .orElse(null);
        return new OrderDetailResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getCurrency(),
                order.getShippingAddress(),
                order.getCancelReason(),
                order.getUser().getFullName(),
                order.getUser().getEmail(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                items,
                history,
                payment);
    }

    private static String generateOrderNumber() {
        String random = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "ORD-" + ORDER_DATE.format(Instant.now()) + "-" + random;
    }

    public record CheckoutResult(OrderDetailResponse order, boolean replayed) {
    }
}
