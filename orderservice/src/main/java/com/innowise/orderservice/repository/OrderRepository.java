package com.innowise.orderservice.repository;

import com.innowise.orderservice.entity.Order;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

/**
 * All queries automatically skip soft-deleted orders (see @SQLRestriction on Order).
 */
public interface OrderRepository extends JpaRepository<Order, Long>, JpaSpecificationExecutor<Order> {

    /**
     * Loads the order with its items in one query (avoids N+1 when building the response).
     */
    @EntityGraph(attributePaths = {"orderItems", "orderItems.item"})
    Optional<Order> findWithItemsById(Long id);

    @EntityGraph(attributePaths = {"orderItems", "orderItems.item"})
    List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);

    boolean existsByIdAndUserId(Long id, Long userId);
}
