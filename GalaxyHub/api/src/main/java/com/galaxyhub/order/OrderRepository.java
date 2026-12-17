package com.galaxyhub.order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<ShopOrder, String> {
    List<ShopOrder> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);

    Optional<ShopOrder> findByOrderIdAndCustomerId(String orderId, UUID customerId);

    Optional<ShopOrder> findByPayflowPaymentId(String paymentId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from ShopOrder o where o.orderId = :id")
    Optional<ShopOrder> lockById(@Param("id") String orderId);

    @Query("select o.orderId from ShopOrder o where o.status = com.galaxyhub.order.OrderStatus.PENDING_PAYMENT "
            + "and o.payflowPaymentId is not null and o.updatedAt < :before order by o.updatedAt")
    List<String> pendingToSync(@Param("before") Instant before);

    @Query(value = "select nextval('shop.order_number_seq')", nativeQuery = true)
    long nextOrderNumber();
}
