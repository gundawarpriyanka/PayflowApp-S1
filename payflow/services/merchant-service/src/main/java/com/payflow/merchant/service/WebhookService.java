package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.merchant.crypto.KeyFormats;
import com.payflow.merchant.crypto.Origins;
import com.payflow.merchant.crypto.SecretCipher;
import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.Merchant;
import com.payflow.merchant.domain.WebhookEndpoint;
import com.payflow.merchant.repo.MerchantRepository;
import com.payflow.merchant.repo.WebhookEndpointRepository;
import com.payflow.merchant.web.Dtos;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class WebhookService {

    public static final int MAX_ENDPOINTS = 10;
    private final WebhookEndpointRepository webhooks;
    private final MerchantRepository merchants;
    private final SecretCipher cipher;
    private final AuditService audit;
    private final Clock clock;

    public WebhookService(WebhookEndpointRepository webhooks, MerchantRepository merchants, SecretCipher cipher, AuditService audit, Clock clock) {
        this.webhooks = webhooks;
        this.merchants = merchants;
        this.cipher = cipher;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Dtos.WebhookView> list(String merchantId) {
        return webhooks.findByMerchantIdAndStatusOrderByCreatedAtDesc(merchantId, Enums.WebhookStatus.ACTIVE).stream().map(Dtos.WebhookView::of).toList();
    }

    @Transactional
    public Dtos.CreatedWebhook create(Caller caller, String merchantId, String url) {
        Merchant m = merchants.findById(merchantId).orElseThrow(() -> ApiException.notFound("Merchant not found"));
        if (m.getStatus() == Enums.MerchantStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Suspended merchants cannot add webhook endpoints");
        }
        String u = url.trim();
        if (!Origins.isHttpUrl(u) || u.contains("#")) throw ApiException.badRequest("url must be an absolute http(s) URL without a fragment");
        if (webhooks.countByMerchantIdAndStatus(merchantId, Enums.WebhookStatus.ACTIVE) >= MAX_ENDPOINTS) {
            throw ApiException.conflict("conflict", "At most " + MAX_ENDPOINTS + " webhook endpoints per merchant");
        }
        String secret = KeyFormats.newWebhookSecret();
        WebhookEndpoint w = webhooks.save(new WebhookEndpoint(merchantId, u, cipher.encrypt(secret), clock.instant()));
        audit.record(caller, merchantId, AuditService.WEBHOOK_ENDPOINT_CREATED, Map.of("id", w.getId().toString(), "url", u));
        return new Dtos.CreatedWebhook(w.getId(), w.getUrl(), w.getStatus().name(), secret, w.getCreatedAt());
    }

    @Transactional
    public void delete(Caller caller, String merchantId, String idText) {
        UUID id;
        try { id = UUID.fromString(idText); } catch (IllegalArgumentException e) { throw ApiException.notFound("Webhook endpoint not found"); }
        WebhookEndpoint w = webhooks.findByIdAndMerchantId(id, merchantId)
                .filter(x -> x.getStatus() == Enums.WebhookStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound("Webhook endpoint not found"));
        w.disable();
        audit.record(caller, merchantId, AuditService.WEBHOOK_ENDPOINT_DELETED, Map.of("id", w.getId().toString(), "url", w.getUrl()));
    }
}
