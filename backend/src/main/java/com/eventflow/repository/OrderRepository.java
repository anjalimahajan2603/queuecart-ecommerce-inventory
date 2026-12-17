package com.eventflow.repository;

import com.eventflow.domain.Order;
import com.eventflow.domain.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @Query("select o from Order o join fetch o.user where o.id = :id")
    Optional<Order> findWithUserById(@Param("id") UUID id);

    @Query("select o from Order o join fetch o.user where o.id = :id and o.user.id = :userId")
    Optional<Order> findOwnedWithUser(@Param("id") UUID id, @Param("userId") UUID userId);

    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);

    @Query("select o from Order o join fetch o.user order by o.createdAt desc")
    List<Order> findAllWithUser();

    Optional<Order> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    long countByStatus(OrderStatus status);

    @Query("select coalesce(sum(o.totalAmount), 0) from Order o where o.status in :statuses")
    BigDecimal sumTotalByStatusIn(@Param("statuses") Collection<OrderStatus> statuses);
}
