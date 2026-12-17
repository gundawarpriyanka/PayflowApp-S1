package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.web.ApiException;
import com.payflow.merchant.crypto.Origins;
import com.payflow.merchant.crypto.SecretCipher;
import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.Merchant;
import com.payflow.merchant.domain.PortalUser;
import com.payflow.merchant.repo.MerchantRepository;
import com.payflow.merchant.repo.UserRepository;
import com.payflow.merchant.repo.WebhookEndpointRepository;
import com.payflow.merchant.web.Dtos;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MerchantService {

    private final MerchantRepository merchants;
    private final UserRepository users;
    private final WebhookEndpointRepository webhooks;
    private final ApiKeyService apiKeys;
    private final SecretCipher cipher;
    private final AuditService audit;
    private final Clock clock;

    public MerchantService(MerchantRepository merchants, UserRepository users, WebhookEndpointRepository webhooks,
                           ApiKeyService apiKeys, SecretCipher cipher, AuditService audit, Clock clock) {
        this.merchants = merchants;
        this.users = users;
        this.webhooks = webhooks;
        this.apiKeys = apiKeys;
        this.cipher = cipher;
        this.audit = audit;
        this.clock = clock;
    }

    public Merchant require(String merchantId) {
        return merchants.findById(merchantId).orElseThrow(() -> ApiException.notFound("Merchant not found"));
    }

    @Transactional(readOnly = true)
    public Dtos.MerchantView get(String merchantId) { return Dtos.MerchantView.of(require(merchantId)); }

    @Transactional
    public Dtos.MerchantView updateProfile(Caller caller, String merchantId, Dtos.UpdateProfileRequest r) {
        Merchant m = require(merchantId);
        if (m.getStatus() == Enums.MerchantStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.FORBIDDEN, "merchant_not_active", "Suspended merchants cannot change their profile");
        }
        List<String> changed = new ArrayList<>();
        if (r.businessName() != null) { m.setBusinessName(r.businessName().trim()); changed.add("business_name"); }
        if (r.businessType() != null) { m.setBusinessType(AuthService.blankToNull(r.businessType())); changed.add("business_type"); }
        if (r.ownerName() != null) { m.setOwnerName(r.ownerName().trim()); changed.add("owner_name"); }
        if (r.mobile() != null) { m.setMobile(r.mobile().trim()); changed.add("mobile"); }
        if (r.website() != null) {
            String w = AuthService.blankToNull(r.website());
            if (w != null && !Origins.isHttpUrl(w)) throw ApiException.badRequest("website must be an absolute http(s) URL");
            m.setWebsite(w);
            changed.add("website");
        }
        if (r.allowedRedirectOrigins() != null) {
            LinkedHashSet<String> origins = new LinkedHashSet<>();
            for (String o : r.allowedRedirectOrigins()) {
                String n = Origins.normaliseOrigin(o);
                if (n == null) throw ApiException.badRequest("allowed_redirect_origins entries must be origins like https://shop.example.com (got '" + o + "')");
                origins.add(n);
            }
            m.setAllowedRedirectOrigins(new ArrayList<>(origins));
            changed.add("allowed_redirect_origins");
        }
        if (!changed.isEmpty()) {
            m.touch(clock.instant());
            audit.record(caller, merchantId, AuditService.PROFILE_UPDATED, Map.of("fields", changed));
        }
        return Dtos.MerchantView.of(m);
    }

    // ---------------- admin ----------------

    @Transactional(readOnly = true)
    public Dtos.PageResponse<Dtos.AdminMerchantView> search(String status, String q, int page, int size) {
        Specification<Merchant> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (status != null && !status.isBlank()) ps.add(cb.equal(root.get("status"), parseStatus(status)));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                ps.add(cb.or(cb.like(cb.lower(root.get("merchantId")), like, '\\'),
                        cb.like(cb.lower(root.get("businessName")), like, '\\'),
                        cb.like(cb.lower(root.get("email")), like, '\\')));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
        Page<Merchant> p = merchants.findAll(spec, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));
        Map<String, String> emails = users.findByMerchantIdIn(p.getContent().stream().map(Merchant::getMerchantId).toList())
                .stream().collect(Collectors.toMap(PortalUser::getMerchantId, PortalUser::getEmail, (a, b) -> a));
        List<Dtos.AdminMerchantView> data = p.getContent().stream()
                .map(m -> Dtos.AdminMerchantView.of(m, emails.get(m.getMerchantId()))).toList();
        return new Dtos.PageResponse<>(data, page, size, p.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Dtos.AdminMerchantView adminGet(String merchantId) {
        Merchant m = require(merchantId);
        String email = users.findByMerchantIdIn(List.of(merchantId)).stream().map(PortalUser::getEmail).findFirst().orElse(null);
        return Dtos.AdminMerchantView.of(m, email);
    }

    @Transactional
    public Dtos.AdminMerchantView changeStatus(Caller caller, String merchantId, Dtos.StatusChangeRequest r) {
        Enums.MerchantStatus target = parseStatus(r.status());
        if (target != Enums.MerchantStatus.ACTIVE && target != Enums.MerchantStatus.SUSPENDED) {
            throw ApiException.badRequest("status must be ACTIVE or SUSPENDED");
        }
        Merchant m = require(merchantId);
        Enums.MerchantStatus from = m.getStatus();
        if (from != target) {
            m.setStatus(target, clock.instant());
            if (target == Enums.MerchantStatus.ACTIVE) apiKeys.ensurePublishableKey(merchantId);
            Map<String, Object> details = new LinkedHashMap<>();
            details.put("from", from.name());
            details.put("to", target.name());
            details.put("reason", r.reason());
            audit.record(caller, merchantId, AuditService.MERCHANT_STATUS_CHANGED, details);
        }
        return adminGet(merchantId);
    }

    @Transactional(readOnly = true)
    public Dtos.MerchantStats stats() {
        return new Dtos.MerchantStats(merchants.count(),
                merchants.countByStatus(Enums.MerchantStatus.ACTIVE),
                merchants.countByStatus(Enums.MerchantStatus.PENDING_VERIFICATION),
                merchants.countByStatus(Enums.MerchantStatus.SUSPENDED));
    }

    @Transactional(readOnly = true)
    public Dtos.PageResponse<Dtos.AdminUserView> users(String role, int page, int size) {
        PageRequest pr = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PortalUser> p;
        if (role == null || role.isBlank()) {
            p = users.findAll(pr);
        } else {
            Enums.Role r;
            try { r = Enums.Role.valueOf(role.trim().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { throw ApiException.badRequest("role must be MERCHANT or ADMIN"); }
            p = users.findByRole(r, pr);
        }
        return new Dtos.PageResponse<>(p.getContent().stream().map(Dtos.AdminUserView::of).toList(), page, size, p.getTotalElements());
    }

    // ---------------- internal ----------------

    @Transactional(readOnly = true)
    public Dtos.InternalMerchant internal(String merchantId) {
        Merchant m = require(merchantId);
        List<Dtos.InternalWebhook> hooks = webhooks.findByMerchantIdAndStatusOrderByCreatedAtDesc(merchantId, Enums.WebhookStatus.ACTIVE)
                .stream().map(w -> new Dtos.InternalWebhook(w.getId(), w.getUrl(), cipher.decrypt(w.getSecretCiphertext()))).toList();
        return new Dtos.InternalMerchant(m.getMerchantId(), m.getBusinessName(), m.getStatus().name(), m.getAllowedRedirectOrigins(), hooks);
    }

    static Enums.MerchantStatus parseStatus(String s) {
        try { return Enums.MerchantStatus.valueOf(s.trim().toUpperCase(Locale.ROOT)); }
        catch (RuntimeException e) { throw ApiException.badRequest("Unknown merchant status '" + s + "'"); }
    }
}
