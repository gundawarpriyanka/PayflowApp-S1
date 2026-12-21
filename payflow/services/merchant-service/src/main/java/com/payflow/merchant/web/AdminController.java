package com.payflow.merchant.web;

import com.payflow.common.security.Caller;
import com.payflow.merchant.service.AuditService;
import com.payflow.merchant.service.CallerGuard;
import com.payflow.merchant.service.MerchantService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/** PayFlow back-office endpoints (admin JWT via gateway). */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    private final MerchantService merchants;
    private final AuditService audit;

    public AdminController(MerchantService merchants, AuditService audit) {
        this.merchants = merchants;
        this.audit = audit;
    }

    @GetMapping("/merchants")
    public Dtos.PageResponse<Dtos.AdminMerchantView> list(HttpServletRequest req, @RequestParam(required = false) String status,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(required = false) Integer page,
                                                          @RequestParam(required = false) Integer size) {
        CallerGuard.admin(Caller.from(req));
        return merchants.search(status, q, Paging.page(page), Paging.size(size));
    }

    @GetMapping("/merchants/stats")
    public Dtos.MerchantStats stats(HttpServletRequest req) {
        CallerGuard.admin(Caller.from(req));
        return merchants.stats();
    }

    @GetMapping("/merchants/{merchantId}")
    public Dtos.AdminMerchantView get(HttpServletRequest req, @PathVariable String merchantId) {
        CallerGuard.admin(Caller.from(req));
        return merchants.adminGet(merchantId);
    }

    @PostMapping("/merchants/{merchantId}/status")
    public Dtos.AdminMerchantView changeStatus(HttpServletRequest req, @PathVariable String merchantId,
                                               @Valid @RequestBody Dtos.StatusChangeRequest body) {
        Caller c = Caller.from(req);
        CallerGuard.admin(c);
        return merchants.changeStatus(c, merchantId, body);
    }

    @GetMapping("/audit-logs")
    public Dtos.PageResponse<Dtos.AuditView> auditLogs(HttpServletRequest req, @RequestParam(name = "merchant_id", required = false) String merchantId,
                                                       @RequestParam(required = false) String action,
                                                       @RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer size) {
        CallerGuard.admin(Caller.from(req));
        return audit.search(merchantId, action, Paging.page(page), Paging.size(size));
    }

    @GetMapping("/users")
    public Dtos.PageResponse<Dtos.AdminUserView> users(HttpServletRequest req, @RequestParam(required = false) String role,
                                                       @RequestParam(required = false) Integer page,
                                                       @RequestParam(required = false) Integer size) {
        CallerGuard.admin(Caller.from(req));
        return merchants.users(role, Paging.page(page), Paging.size(size));
    }
}
