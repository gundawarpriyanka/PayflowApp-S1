package com.payflow.merchant.web;

import com.payflow.common.security.Caller;
import com.payflow.merchant.service.ApiKeyService;
import com.payflow.merchant.service.CallerGuard;
import com.payflow.merchant.service.MerchantService;
import com.payflow.merchant.service.WebhookService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Merchant portal endpoints (merchant JWT via gateway). */
@RestController
@RequestMapping("/api/v1")
public class MerchantController {

    private final MerchantService merchants;
    private final ApiKeyService apiKeys;
    private final WebhookService webhooks;

    public MerchantController(MerchantService merchants, ApiKeyService apiKeys, WebhookService webhooks) {
        this.merchants = merchants;
        this.apiKeys = apiKeys;
        this.webhooks = webhooks;
    }

    @GetMapping("/merchants/me")
    public Dtos.MerchantView me(HttpServletRequest req) {
        return merchants.get(CallerGuard.portalMerchant(Caller.from(req)));
    }

    @PatchMapping("/merchants/me")
    public Dtos.MerchantView update(HttpServletRequest req, @Valid @RequestBody Dtos.UpdateProfileRequest body) {
        Caller c = Caller.from(req);
        return merchants.updateProfile(c, CallerGuard.portalMerchant(c), body);
    }

    @GetMapping("/api-keys")
    public Dtos.DataResponse<Dtos.ApiKeyView> listKeys(HttpServletRequest req) {
        return new Dtos.DataResponse<>(apiKeys.list(CallerGuard.portalMerchant(Caller.from(req))));
    }

    @PostMapping("/api-keys")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.CreatedApiKey createKey(HttpServletRequest req, @RequestBody(required = false) Dtos.CreateApiKeyRequest body) {
        Caller c = Caller.from(req);
        return apiKeys.create(c, CallerGuard.portalMerchant(c), body == null ? null : body.type());
    }

    @PostMapping("/api-keys/{keyId}/revoke")
    public Dtos.ApiKeyView revokeKey(HttpServletRequest req, @PathVariable String keyId) {
        Caller c = Caller.from(req);
        return apiKeys.revoke(c, CallerGuard.portalMerchant(c), keyId);
    }

    @GetMapping("/webhook-endpoints")
    public Dtos.DataResponse<Dtos.WebhookView> listWebhooks(HttpServletRequest req) {
        return new Dtos.DataResponse<>(webhooks.list(CallerGuard.portalMerchant(Caller.from(req))));
    }

    @PostMapping("/webhook-endpoints")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.CreatedWebhook createWebhook(HttpServletRequest req, @Valid @RequestBody Dtos.CreateWebhookRequest body) {
        Caller c = Caller.from(req);
        return webhooks.create(c, CallerGuard.portalMerchant(c), body.url());
    }

    @DeleteMapping("/webhook-endpoints/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWebhook(HttpServletRequest req, @PathVariable String id) {
        Caller c = Caller.from(req);
        webhooks.delete(c, CallerGuard.portalMerchant(c), id);
    }
}
