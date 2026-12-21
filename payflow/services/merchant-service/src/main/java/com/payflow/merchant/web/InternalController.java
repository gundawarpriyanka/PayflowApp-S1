package com.payflow.merchant.web;

import com.payflow.merchant.service.ApiKeyService;
import com.payflow.merchant.service.MerchantService;
import org.springframework.web.bind.annotation.*;

/** Service-to-service endpoints (X-Internal-Token checked by payflow-common's InternalTokenFilter). Never routed by the gateway. */
@RestController
@RequestMapping("/internal/v1")
public class InternalController {

    private final ApiKeyService apiKeys;
    private final MerchantService merchants;

    public InternalController(ApiKeyService apiKeys, MerchantService merchants) {
        this.apiKeys = apiKeys;
        this.merchants = merchants;
    }

    @PostMapping("/api-keys/verify")
    public Dtos.VerifyKeyResponse verify(@RequestBody Dtos.VerifyKeyRequest body) {
        return apiKeys.verify(body == null ? null : body.apiKey());
    }

    @GetMapping("/merchants/{merchantId}")
    public Dtos.InternalMerchant merchant(@PathVariable String merchantId) {
        return merchants.internal(merchantId);
    }
}
