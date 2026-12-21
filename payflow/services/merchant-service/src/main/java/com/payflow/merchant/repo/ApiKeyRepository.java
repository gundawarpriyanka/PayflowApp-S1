package com.payflow.merchant.repo;

import com.payflow.merchant.domain.ApiKey;
import com.payflow.merchant.domain.Enums;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {
    List<ApiKey> findByMerchantIdOrderByCreatedAtDesc(String merchantId);
    List<ApiKey> findByPrefixAndStatus(String prefix, Enums.KeyStatus status);
    Optional<ApiKey> findByKeyIdAndMerchantId(UUID keyId, String merchantId);
    boolean existsByMerchantIdAndTypeAndStatus(String merchantId, Enums.KeyType type, Enums.KeyStatus status);

    /** Best-effort usage stamp, at most once a minute per key to avoid a write per request. */
    @Modifying
    @Query("update ApiKey k set k.lastUsedAt = :now where k.keyId = :id and (k.lastUsedAt is null or k.lastUsedAt < :threshold)")
    int touchLastUsed(@Param("id") UUID id, @Param("now") Instant now, @Param("threshold") Instant threshold);
}
