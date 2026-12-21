package com.payflow.payment.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String>, JpaSpecificationExecutor<Payment> {

    Optional<Payment> findByCheckoutTokenHash(String checkoutTokenHash);

    Optional<Payment> findByPaymentIdAndMerchantId(String paymentId, String merchantId);

    boolean existsByMerchantIdAndOrderIdAndStatus(String merchantId, String orderId, String status);

    @Query("select p.paymentId from Payment p where p.status = :status and p.expiresAt < :now order by p.expiresAt")
    List<String> findIdsByStatusAndExpiresAtBefore(String status, Instant now, Pageable page);

    @Query("select p.paymentId from Payment p where p.status = :status and p.updatedAt < :before order by p.updatedAt")
    List<String> findIdsByStatusAndUpdatedAtBefore(String status, Instant before, Pageable page);
}
