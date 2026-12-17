package com.galaxyhub.order;

import java.time.Instant;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {
    List<StockReservation> findByOrderIdAndStatus(String orderId, String status);

    @Query("select distinct r.orderId from StockReservation r where r.status = 'ACTIVE' and r.expiresAt < :now")
    List<String> expiredActiveOrderIds(@Param("now") Instant now);
}
