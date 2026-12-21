package com.galaxyhub.order;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, Long> {
    List<OrderItem> findByOrderIdOrderByIdAsc(String orderId);

    List<OrderItem> findByOrderIdInOrderByIdAsc(Collection<String> orderIds);
}
