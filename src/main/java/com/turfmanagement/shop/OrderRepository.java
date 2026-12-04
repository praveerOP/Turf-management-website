package com.turfmanagement.shop;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

    /** Fetches items in the same query (no N+1 when listing a customer's orders). */
    @EntityGraph(attributePaths = "items")
    List<CustomerOrder> findByCustomerEmailOrderByCreatedAtDesc(String email);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update CustomerOrder o set o.status = com.turfmanagement.shop.OrderStatus.CANCELLED
            where o.id = :id and o.status = com.turfmanagement.shop.OrderStatus.PLACED
            """)
    int cancelIfPlaced(@Param("id") UUID id);
}
