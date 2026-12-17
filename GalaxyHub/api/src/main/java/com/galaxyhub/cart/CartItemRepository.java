package com.galaxyhub.cart;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, CartItem.Key> {
    List<CartItem> findByCustomerIdOrderByAddedAtAsc(UUID customerId);

    @Modifying
    @Query("delete from CartItem c where c.customerId = :customerId")
    int clear(@Param("customerId") UUID customerId);

    @Modifying
    @Query(value = "insert into shop.carts(customer_id, updated_at) values (:customerId, now()) "
            + "on conflict (customer_id) do update set updated_at = now()", nativeQuery = true)
    void touchCart(@Param("customerId") UUID customerId);
}
