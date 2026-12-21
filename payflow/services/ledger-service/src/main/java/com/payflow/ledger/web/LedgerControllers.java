package com.payflow.ledger.web;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.ledger.service.LedgerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** All HTTP endpoints of the ledger service (internal, merchant, admin). */
@RestController
public class LedgerControllers {

    private final LedgerService ledger;

    public LedgerControllers(LedgerService ledger) {
        this.ledger = ledger;
    }

    public record PaymentCreditRequest(
            @Size(max = 64) String eventId,
            @NotBlank @Size(max = 64) String paymentId,
            @NotBlank @Size(max = 32) String merchantId,
            @NotNull @Positive Long amount,
            @NotBlank String currency,
            Boolean hold) {}

    public record PayoutRequest(@NotNull @Positive @Max(10_000_000_000L) Long amount) {}

    // ------------------------------------------------------------- internal (service-to-service)

    @PostMapping("/internal/v1/ledger/payment-credits")
    public Map<String, Object> paymentCredit(@Valid @RequestBody PaymentCreditRequest req) {
        var r = ledger.creditPayment(req.eventId(), req.paymentId(), req.merchantId(), req.amount(), req.currency(),
                Boolean.TRUE.equals(req.hold()));
        return result(r);
    }

    @PostMapping("/internal/v1/ledger/holds/{paymentId}/release")
    public Map<String, Object> release(@PathVariable String paymentId) {
        return result(ledger.releaseHold(paymentId));
    }

    @PostMapping("/internal/v1/ledger/holds/{paymentId}/reverse")
    public Map<String, Object> reverse(@PathVariable String paymentId) {
        return result(ledger.reverseHold(paymentId));
    }

    @GetMapping("/internal/v1/balances/{merchantId}")
    public Map<String, Object> internalBalance(@PathVariable String merchantId) {
        return ledger.balance(merchantId);
    }

    // ------------------------------------------------------------- merchant

    @GetMapping("/api/v1/balance")
    public Map<String, Object> balance(HttpServletRequest http) {
        return ledger.balance(Caller.from(http).requireMerchant());
    }

    @GetMapping("/api/v1/ledger/entries")
    public Map<String, Object> entries(HttpServletRequest http,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        String merchantId = Caller.from(http).requireMerchant();
        return ledger.entries(merchantId, checkPage(page), checkSize(size));
    }

    @PostMapping("/api/v1/payouts")
    public ResponseEntity<Map<String, Object>> createPayout(HttpServletRequest http, @Valid @RequestBody PayoutRequest req) {
        String merchantId = Caller.from(http).requireMerchant();
        return ResponseEntity.status(HttpStatus.CREATED).body(ledger.createPayout(merchantId, req.amount()));
    }

    @GetMapping("/api/v1/payouts")
    public Map<String, Object> payouts(HttpServletRequest http,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        String merchantId = Caller.from(http).requireMerchant();
        return ledger.payouts(merchantId, checkPage(page), checkSize(size));
    }

    // ------------------------------------------------------------- admin

    @GetMapping("/api/v1/admin/ledger/summary")
    public Map<String, Object> summary(HttpServletRequest http) {
        Caller.from(http).requireAdmin();
        return ledger.adminSummary();
    }

    @GetMapping("/api/v1/admin/ledger/entries")
    public Map<String, Object> adminEntries(HttpServletRequest http,
                                            @RequestParam(name = "merchant_id", required = false) String merchantId,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        Caller.from(http).requireAdmin();
        return ledger.entries(merchantId == null || merchantId.isBlank() ? null : merchantId, checkPage(page), checkSize(size));
    }

    private static Map<String, Object> result(LedgerService.PostResult r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("entry_id", r.entryId());
        m.put("duplicate", r.duplicate());
        return m;
    }

    private static int checkPage(int page) {
        if (page < 0) throw ApiException.badRequest("page must be >= 0");
        return page;
    }

    private static int checkSize(int size) {
        if (size < 1 || size > 100) throw ApiException.badRequest("size must be between 1 and 100");
        return size;
    }
}
