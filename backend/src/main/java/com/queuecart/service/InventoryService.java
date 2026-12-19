package com.queuecart.service;

import com.queuecart.domain.InventoryReservation;
import com.queuecart.domain.Product;
import com.queuecart.domain.ReservationItem;
import com.queuecart.domain.ReservationStatus;
import com.queuecart.events.OrderLine;
import com.queuecart.exception.InventoryRejectedException;
import com.queuecart.repository.InventoryReservationRepository;
import com.queuecart.repository.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Inventory bounded context. Stock is reserved and released with row-level
 * pessimistic write locks ({@code SELECT ... FOR UPDATE}) acquired in a
 * deterministic product-id order to avoid deadlocks between concurrent orders.
 * The {@code @Version} column on {@link Product} remains as a lost-update guard
 * for every other write path (admin edits/restocks).
 */
@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    private final ProductRepository productRepository;
    private final InventoryReservationRepository reservationRepository;

    public InventoryService(ProductRepository productRepository, InventoryReservationRepository reservationRepository) {
        this.productRepository = productRepository;
        this.reservationRepository = reservationRepository;
    }

    /**
     * Reserves stock for every line of an order, or rejects the whole order.
     * Throws {@link InventoryRejectedException} when any product is missing,
     * inactive, or short on stock. Must run inside a transaction: a rejection
     * rolls back every stock decrement made for earlier lines.
     */
    @Transactional
    public void reserve(UUID orderId, List<OrderLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new InventoryRejectedException("Order has no lines to reserve");
        }
        if (reservationRepository.existsByOrderId(orderId)) {
            log.info("Inventory already reserved for order {}; skipping duplicate reservation", orderId);
            return;
        }
        List<OrderLine> ordered = lines.stream()
                .sorted(Comparator.comparing(OrderLine::productId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();

        InventoryReservation reservation = new InventoryReservation();
        reservation.setOrderId(orderId);
        reservation.setStatus(ReservationStatus.RESERVED);

        for (OrderLine line : ordered) {
            if (line.productId() == null || line.quantity() <= 0) {
                throw new InventoryRejectedException("Order contains an invalid line item");
            }
            Product product = productRepository.findByIdForUpdate(line.productId()).orElse(null);
            String label = line.productName() != null ? line.productName() : String.valueOf(line.productId());
            if (product == null || !product.isActive()) {
                throw new InventoryRejectedException("Product " + label + " is no longer available");
            }
            if (product.getStockQuantity() < line.quantity()) {
                throw new InventoryRejectedException("Insufficient stock for " + product.getName()
                        + ": requested " + line.quantity() + ", available " + product.getStockQuantity());
            }
            product.setStockQuantity(product.getStockQuantity() - line.quantity());
            productRepository.save(product);

            ReservationItem item = new ReservationItem();
            item.setProductId(product.getId());
            item.setSku(product.getSku());
            item.setQuantity(line.quantity());
            reservation.addItem(item);
        }
        reservationRepository.save(reservation);
    }

    /**
     * Releases a RESERVED reservation and returns the stock to each product.
     * Idempotent: returns {@code false} when there is nothing to release.
     */
    @Transactional
    public boolean release(UUID orderId) {
        InventoryReservation reservation = reservationRepository.findByOrderId(orderId).orElse(null);
        if (reservation == null || reservation.getStatus() != ReservationStatus.RESERVED) {
            return false;
        }
        List<ReservationItem> items = reservation.getItems().stream()
                .sorted(Comparator.comparing(ReservationItem::getProductId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .toList();
        for (ReservationItem item : items) {
            productRepository.findByIdForUpdate(item.getProductId()).ifPresentOrElse(product -> {
                product.setStockQuantity(product.getStockQuantity() + item.getQuantity());
                productRepository.save(product);
            }, () -> log.warn("Product {} from reservation {} no longer exists; stock not restored",
                    item.getProductId(), reservation.getId()));
        }
        reservation.setStatus(ReservationStatus.RELEASED);
        reservationRepository.save(reservation);
        return true;
    }
}
