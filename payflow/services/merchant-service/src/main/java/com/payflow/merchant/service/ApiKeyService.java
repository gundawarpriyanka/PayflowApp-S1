package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.merchant.crypto.ApiKeyHasher;
import com.payflow.merchant.crypto.KeyFormats;
import com.payflow.merchant.domain.ApiKey;
import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.Merchant;
import com.payflow.merchant.repo.ApiKeyRepository;
import com.payflow.merchant.repo.MerchantRepository;
import com.payflow.merchant.web.Dtos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class ApiKeyService {

    private static final Logger log = LoggerFactory.getLogger(ApiKeyService.class);
    public static final String SHOW_ONCE_WARNING = "Store this key now. It will not be shown again.";

    private final ApiKeyRepository keys;
    private final MerchantRepository merchants;
    private final ApiKeyHasher hasher;
    private final AuditService audit;
    private final Clock clock;

    public ApiKeyService(ApiKeyRepository keys, MerchantRepository merchants, ApiKeyHasher hasher, AuditService audit, Clock clock) {
        this.keys = keys;
        this.merchants = merchants;
        this.hasher = hasher;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Dtos.ApiKeyView> list(String merchantId) {
        return keys.findByMerchantIdOrderByCreatedAtDesc(merchantId).stream().map(Dtos.ApiKeyView::of).toList();
    }

    @Transactional
    public Dtos.CreatedApiKey create(Caller caller, String merchantId, String requestedType) {
        Merchant m = merchants.findById(merchantId).orElseThrow(() -> ApiException.notFound("Merchant not found"));
        if (m.getStatus() != Enums.MerchantStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Only ACTIVE merchants can create API keys (status " + m.getStatus() + ")");
        }
        Enums.KeyType type;
        try {
            type = requestedType == null || requestedType.isBlank() ? Enums.KeyType.SECRET : Enums.KeyType.valueOf(requestedType.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("type must be SECRET or PUBLISHABLE");
        }
        Instant now = clock.instant();
        String plain;
        ApiKey key;
        if (type == Enums.KeyType.SECRET) {
            plain = KeyFormats.newSecretKey();
            key = ApiKey.secret(merchantId, KeyFormats.lookupPrefix(plain), KeyFormats.last4(plain), hasher.hash(plain), now);
        } else {
            plain = KeyFormats.newPublishableKey();
            key = ApiKey.publishable(merchantId, plain, now);
        }
        keys.save(key);
        audit.record(caller, merchantId, AuditService.API_KEY_CREATED, Map.of("key_id", key.getKeyId().toString(), "type", type.name(),
                "display", Dtos.display(key)));
        return new Dtos.CreatedApiKey(key.getKeyId(), type.name(), key.getMode(), plain, Dtos.display(key), key.getStatus().name(),
                key.getCreatedAt(), SHOW_ONCE_WARNING);
    }

    /** Creates the merchant's publishable key if it has none (called on activation). */
    @Transactional
    public void ensurePublishableKey(String merchantId) {
        if (!keys.existsByMerchantIdAndTypeAndStatus(merchantId, Enums.KeyType.PUBLISHABLE, Enums.KeyStatus.ACTIVE)) {
            keys.save(ApiKey.publishable(merchantId, KeyFormats.newPublishableKey(), clock.instant()));
        }
    }

    @Transactional
    public Dtos.ApiKeyView revoke(Caller caller, String merchantId, String keyIdText) {
        UUID keyId;
        try { keyId = UUID.fromString(keyIdText); } catch (IllegalArgumentException e) { throw ApiException.notFound("API key not found"); }
        ApiKey key = keys.findByKeyIdAndMerchantId(keyId, merchantId).orElseThrow(() -> ApiException.notFound("API key not found"));
        if (key.getStatus() != Enums.KeyStatus.REVOKED) {
            key.revoke(clock.instant());
            audit.record(caller, merchantId, AuditService.API_KEY_REVOKED, Map.of("key_id", key.getKeyId().toString(), "type", key.getType().name(),
                    "display", Dtos.display(key)));
        }
        return Dtos.ApiKeyView.of(key);
    }

    /**
     * Verifies a presented key: lookup candidates by the 12-char prefix, then constant-time compare of the
     * HMAC (secret keys) or value (publishable keys). Every candidate is compared (no early exit).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Dtos.VerifyKeyResponse verify(String presented) {
        boolean secret = KeyFormats.looksLikeSecretKey(presented);
        boolean publishable = !secret && KeyFormats.looksLikePublishableKey(presented);
        if (!secret && !publishable) return Dtos.VerifyKeyResponse.invalid();

        List<ApiKey> candidates = keys.findByPrefixAndStatus(KeyFormats.lookupPrefix(presented), Enums.KeyStatus.ACTIVE);
        ApiKey match = null;
        String presentedHash = secret ? hasher.hash(presented) : null;
        for (ApiKey c : candidates) {
            boolean eq;
            if (secret) {
                eq = c.getType() == Enums.KeyType.SECRET && c.getSecretHash() != null
                        && MessageDigest.isEqual(presentedHash.getBytes(StandardCharsets.US_ASCII), c.getSecretHash().getBytes(StandardCharsets.US_ASCII));
            } else {
                eq = c.getType() == Enums.KeyType.PUBLISHABLE && c.getPublishableValue() != null
                        && MessageDigest.isEqual(presented.getBytes(StandardCharsets.US_ASCII), c.getPublishableValue().getBytes(StandardCharsets.US_ASCII));
            }
            if (eq && match == null) match = c;
        }
        if (match == null) return Dtos.VerifyKeyResponse.invalid();
        Merchant m = merchants.findById(match.getMerchantId()).orElse(null);
        if (m == null) return Dtos.VerifyKeyResponse.invalid();
        try {
            Instant now = clock.instant();
            keys.touchLastUsed(match.getKeyId(), now, now.minusSeconds(60));
        } catch (RuntimeException e) {
            log.warn("Could not update last_used_at for key {}: {}", match.getKeyId(), e.getMessage());
        }
        return new Dtos.VerifyKeyResponse(true, match.getKeyId(), m.getMerchantId(), m.getStatus().name(), match.getType().name());
    }
}
