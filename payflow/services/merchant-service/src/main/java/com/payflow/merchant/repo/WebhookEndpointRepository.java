package com.payflow.merchant.repo;

import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.WebhookEndpoint;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, UUID> {
    List<WebhookEndpoint> findByMerchantIdAndStatusOrderByCreatedAtDesc(String merchantId, Enums.WebhookStatus status);
    long countByMerchantIdAndStatus(String merchantId, Enums.WebhookStatus status);
    Optional<WebhookEndpoint> findByIdAndMerchantId(UUID id, String merchantId);
}
