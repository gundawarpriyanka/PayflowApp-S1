package com.payflow.merchant.service;

import com.payflow.common.security.Caller;
import com.payflow.common.util.Ids;
import com.payflow.common.web.ApiException;
import com.payflow.merchant.config.MerchantProperties;
import com.payflow.merchant.crypto.JwtService;
import com.payflow.merchant.crypto.KeyFormats;
import com.payflow.merchant.crypto.Origins;
import com.payflow.merchant.domain.*;
import com.payflow.merchant.repo.*;
import com.payflow.merchant.web.Dtos;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class AuthService {

    public static final int MAX_FAILED_LOGINS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(5);
    public static final Duration VERIFICATION_TTL = Duration.ofHours(24);
    private static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final MerchantRepository merchants;
    private final UserRepository users;
    private final EmailVerificationRepository verifications;
    private final DevMailRepository mailbox;
    private final ApiKeyService apiKeys;
    private final AuditService audit;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final MerchantProperties props;
    private final Clock clock;
    private final String dummyHash;

    public AuthService(MerchantRepository merchants, UserRepository users, EmailVerificationRepository verifications,
                       DevMailRepository mailbox, ApiKeyService apiKeys, AuditService audit, PasswordEncoder encoder,
                       JwtService jwt, MerchantProperties props, Clock clock) {
        this.merchants = merchants;
        this.users = users;
        this.verifications = verifications;
        this.mailbox = mailbox;
        this.apiKeys = apiKeys;
        this.audit = audit;
        this.encoder = encoder;
        this.jwt = jwt;
        this.props = props;
        this.clock = clock;
        // used to equalise timing for unknown e-mails (no user enumeration through response time)
        this.dummyHash = encoder.encode("timing-equaliser-" + UUID.randomUUID());
    }

    public static String normaliseEmail(String email) { return email == null ? null : email.trim().toLowerCase(Locale.ROOT); }

    @Transactional
    public Dtos.RegisterResponse register(Dtos.RegisterRequest r) {
        String email = normaliseEmail(r.email());
        if (users.existsByEmail(email)) throw ApiException.conflict("conflict", "An account with this email already exists");
        String website = blankToNull(r.website());
        if (website != null && !Origins.isHttpUrl(website)) throw ApiException.badRequest("website must be an absolute http(s) URL");
        Instant now = clock.instant();

        String merchantId;
        do { merchantId = Ids.prefixed("MER-", 8); } while (merchants.existsById(merchantId));

        Merchant m = new Merchant(merchantId, r.businessName().trim(), blankToNull(r.businessType()), r.ownerName().trim(), email,
                r.mobile().trim(), website, Optional.ofNullable(blankToNull(r.country())).orElse("IN"),
                Optional.ofNullable(blankToNull(r.defaultCurrency())).orElse("INR"), now);
        if (website != null) m.setAllowedRedirectOrigins(List.of(Origins.originOf(website)));
        // lifecycle: REGISTERED -> PENDING_VERIFICATION as soon as the verification e-mail is "sent"
        m.setStatus(Enums.MerchantStatus.PENDING_VERIFICATION, now);
        merchants.save(m);

        PortalUser u = new PortalUser(email, encoder.encode(r.password()), r.ownerName().trim(), Enums.Role.MERCHANT, merchantId, now);
        try {
            users.saveAndFlush(u);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("conflict", "An account with this email already exists");
        }

        String token = KeyFormats.newVerificationToken();
        verifications.save(new EmailVerification(KeyFormats.sha256Hex(token), merchantId, now, now.plus(VERIFICATION_TTL)));
        String link = props.webBaseUrl().replaceAll("/+$", "") + "/verify-email?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        mailbox.save(new DevMail(email, "Verify your PayFlow account",
                "Hi " + u.getName() + ",\n\nWelcome to PayFlow! Confirm your email address for " + m.getBusinessName()
                        + " (" + merchantId + ") by opening this link within 24 hours:\n" + link + "\n\n- The PayFlow team",
                link, now));

        audit.record(u.getId(), "MERCHANT", merchantId, AuditService.MERCHANT_REGISTERED,
                Map.of("business_name", m.getBusinessName(), "email", email, "status", m.getStatus().name()));
        return new Dtos.RegisterResponse(merchantId, m.getStatus().name(), props.devMode() ? link : null);
    }

    @Transactional
    public Dtos.VerifyEmailResponse verifyEmail(String token) {
        Instant now = clock.instant();
        EmailVerification v = verifications.findById(KeyFormats.sha256Hex(token.trim()))
                .filter(x -> x.isUsable(now))
                .orElseThrow(() -> ApiException.badRequest("Invalid or expired verification token"));
        v.markUsed(now);
        Merchant m = merchants.findById(v.getMerchantId()).orElseThrow(() -> ApiException.notFound("Merchant not found"));
        String from = m.getStatus().name();
        if (m.getStatus() == Enums.MerchantStatus.REGISTERED || m.getStatus() == Enums.MerchantStatus.PENDING_VERIFICATION) {
            m.setStatus(Enums.MerchantStatus.ACTIVE, now); // auto-approval in the demo
            apiKeys.ensurePublishableKey(m.getMerchantId());
        }
        audit.record(null, "MERCHANT", m.getMerchantId(), AuditService.EMAIL_VERIFIED, Map.of("from", from, "to", m.getStatus().name()));
        return new Dtos.VerifyEmailResponse(m.getMerchantId(), m.getStatus().name());
    }

    public record LoginResult(String token, long expiresInSeconds, Dtos.UserView user) {}

    /** Failed attempts are persisted (no rollback for ApiException) so lockout and audit survive the 401. */
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResult login(String rawEmail, String password) {
        String email = normaliseEmail(rawEmail);
        Instant now = clock.instant();
        PortalUser u = users.findByEmail(email).orElse(null);
        if (u == null) {
            encoder.matches(password, dummyHash);
            audit.record(null, "ANONYMOUS", null, AuditService.LOGIN_FAILED, Map.of("reason", "UNKNOWN_EMAIL"));
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        if (u.isLocked(now)) {
            audit.record(u.getId(), u.getRole().name(), u.getMerchantId(), AuditService.LOGIN_FAILED, Map.of("reason", "LOCKED"));
            throw ApiException.unauthorized("Account temporarily locked after repeated failed logins. Try again in a few minutes.");
        }
        if (!encoder.matches(password, u.getPasswordHash())) {
            boolean locked = u.recordFailure(now, MAX_FAILED_LOGINS, LOCK_DURATION);
            audit.record(u.getId(), u.getRole().name(), u.getMerchantId(), AuditService.LOGIN_FAILED,
                    Map.of("reason", "BAD_PASSWORD", "locked", locked));
            throw ApiException.unauthorized(locked
                    ? "Account temporarily locked after repeated failed logins. Try again in a few minutes."
                    : INVALID_CREDENTIALS);
        }
        u.recordSuccess(now);
        audit.record(u.getId(), u.getRole().name(), u.getMerchantId(), AuditService.LOGIN_SUCCESS, Map.of());
        String token = jwt.issue(u.getId(), u.getRole().name(), u.getMerchantId(), u.getEmail(), u.getName());
        return new LoginResult(token, jwt.ttl().toSeconds(), Dtos.UserView.of(u));
    }

    @Transactional(readOnly = true)
    public Dtos.MeResponse me(Caller caller) {
        String userId = CallerGuard.user(caller);
        UUID id;
        try { id = UUID.fromString(userId); } catch (IllegalArgumentException e) { throw ApiException.unauthorized("Login required"); }
        PortalUser u = users.findById(id).orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
        Dtos.MerchantView mv = u.getMerchantId() == null ? null
                : merchants.findById(u.getMerchantId()).map(Dtos.MerchantView::of).orElse(null);
        return new Dtos.MeResponse(Dtos.UserView.of(u), mv);
    }

    @Transactional(readOnly = true)
    public List<Dtos.DevMailView> devMailbox(String email) {
        if (!props.devMode()) throw ApiException.notFound("Not found");
        List<DevMail> mails = (email == null || email.isBlank())
                ? mailbox.findTop20ByOrderByCreatedAtDescIdDesc()
                : mailbox.findTop20ByToEmailOrderByCreatedAtDescIdDesc(normaliseEmail(email));
        return mails.stream().map(d -> new Dtos.DevMailView(d.getId(), d.getToEmail(), d.getSubject(), d.getBody(), d.getLink(),
                d.getCreatedAt())).toList();
    }

    static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
