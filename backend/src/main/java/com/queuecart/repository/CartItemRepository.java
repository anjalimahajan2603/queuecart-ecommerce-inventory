package com.queuecart.repository;

import com.queuecart.domain.CartItem;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    @EntityGraph(attributePaths = "product")
    List<CartItem> findByUserIdOrderByCreatedAtAsc(UUID userId);

    @EntityGraph(attributePaths = "product")
    Optional<CartItem> findByUserIdAndProductId(UUID userId, UUID productId);

    Optional<CartItem> findByIdAndUserId(UUID id, UUID userId);

    void deleteByUserId(UUID userId);
}
