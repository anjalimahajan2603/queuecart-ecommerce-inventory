package com.eventflow.service;

import com.eventflow.domain.OrderStatus;
import com.eventflow.domain.OutboxStatus;
import com.eventflow.domain.Product;
import com.eventflow.dto.AdminStatsResponse;
import com.eventflow.dto.DeadLetterResponse;
import com.eventflow.repository.DeadLetterEventRepository;
import com.eventflow.repository.OrderRepository;
import com.eventflow.repository.OutboxEventRepository;
import com.eventflow.repository.ProductRepository;
import com.eventflow.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminService {

    private static final int LOW_STOCK_THRESHOLD = 5;
    private static final List<OrderStatus> REVENUE_STATUSES =
            List.of(OrderStatus.CONFIRMED, OrderStatus.SHIPPED, OrderStatus.DELIVERED);

    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final DeadLetterEventRepository deadLetterEventRepository;

    public AdminService(ProductRepository productRepository,
                        UserRepository userRepository,
                        OrderRepository orderRepository,
                        OutboxEventRepository outboxEventRepository,
                        DeadLetterEventRepository deadLetterEventRepository) {
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.orderRepository = orderRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.deadLetterEventRepository = deadLetterEventRepository;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse stats() {
        List<Product> products = productRepository.findAll();
        long activeProducts = products.stream().filter(Product::isActive).count();
        long lowStock = products.stream()
                .filter(product -> product.isActive() && product.getStockQuantity() <= LOW_STOCK_THRESHOLD)
                .count();

        Map<String, Long> ordersByStatus = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            ordersByStatus.put(status.name(), orderRepository.countByStatus(status));
        }

        BigDecimal revenue = orderRepository.sumTotalByStatusIn(REVENUE_STATUSES);
        if (revenue == null) {
            revenue = BigDecimal.ZERO;
        }

        return new AdminStatsResponse(
                products.size(),
                activeProducts,
                lowStock,
                userRepository.count(),
                orderRepository.count(),
                ordersByStatus,
                revenue,
                outboxEventRepository.countByStatus(OutboxStatus.PENDING),
                deadLetterEventRepository.count());
    }

    @Transactional(readOnly = true)
    public List<DeadLetterResponse> deadLetters() {
        return deadLetterEventRepository.findAllByOrderByReceivedAtDesc().stream()
                .map(DeadLetterResponse::from)
                .toList();
    }
}
