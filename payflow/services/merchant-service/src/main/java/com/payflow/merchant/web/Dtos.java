package com.payflow.merchant.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.payflow.merchant.crypto.KeyFormats;
import com.payflow.merchant.domain.ApiKey;
import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.Merchant;
import com.payflow.merchant.domain.PortalUser;
import com.payflow.merchant.domain.WebhookEndpoint;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request/response shapes. Field names are camelCase in Java and rendered snake_case by the global
 * Jackson naming strategy ({@code spring.jackson.property-naming-strategy=SNAKE_CASE}).
 */
public final class Dtos {
    private Dtos() {}

    public static final String PASSWORD_RULE = "^(?=.*[A-Za-z])(?=.*\\d).{8,128}$";

    // ---------- requests ----------
    public record RegisterRequest(
            @NotBlank @Size(max = 200) String businessName,
            @Size(max = 100) String businessType,
            @NotBlank @Size(max = 200) String ownerName,
            @NotBlank @Size(max = 320) @Email(regexp = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$", message = "must be a valid email address") String email,
            @NotBlank @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "must be 10-15 digits") String mobile,
            @Size(max = 500) String website,
            @Size(max = 60) String country,
            @Pattern(regexp = "^INR$", message = "must be INR") String defaultCurrency,
            @NotBlank @Pattern(regexp = PASSWORD_RULE, message = "must be at least 8 characters and contain a letter and a digit") String password) {
        @Override public String toString() { return "RegisterRequest[email=" + email + "]"; } // never log the password
    }

    public record VerifyEmailRequest(@NotBlank @Size(max = 200) String token) {}

    public record LoginRequest(@NotBlank @Size(max = 320) String email, @NotBlank @Size(max = 200) String password) {
        @Override public String toString() { return "LoginRequest[email=" + email + "]"; }
    }

    public record UpdateProfileRequest(
            @Size(min = 1, max = 200) String businessName,
            @Size(max = 100) String businessType,
            @Size(min = 1, max = 200) String ownerName,
            @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "must be 10-15 digits") String mobile,
            @Size(max = 500) String website,
            @Size(max = 20) List<@NotBlank @Size(max = 200) String> allowedRedirectOrigins) {}

    public record CreateApiKeyRequest(String type) {}

    public record CreateWebhookRequest(@NotBlank @Size(max = 2048) String url) {}

    public record StatusChangeRequest(@NotBlank String status, @Size(max = 500) String reason) {}

    public record VerifyKeyRequest(String apiKey) {}

    // ---------- responses ----------
    public record PageResponse<T>(List<T> data, int page, int size, long total) {}

    public record DataResponse<T>(List<T> data) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RegisterResponse(String merchantId, String status, String devVerificationUrl) {}

    public record VerifyEmailResponse(String merchantId, String status) {}

    public record UserView(UUID id, String email, String name, String role, String merchantId) {
        public static UserView of(PortalUser u) {
            return new UserView(u.getId(), u.getEmail(), u.getName(), u.getRole().name(), u.getMerchantId());
        }
    }

    public record LoginResponse(String accessToken, String tokenType, long expiresIn, UserView user) {}

    public record MeResponse(UserView user, MerchantView merchant) {}

    public record MerchantView(String merchantId, String businessName, String businessType, String ownerName, String email,
                               String mobile, String website, String country, String defaultCurrency, String status,
                               List<String> allowedRedirectOrigins, Instant createdAt, Instant updatedAt) {
        public static MerchantView of(Merchant m) {
            return new MerchantView(m.getMerchantId(), m.getBusinessName(), m.getBusinessType(), m.getOwnerName(), m.getEmail(),
                    m.getMobile(), m.getWebsite(), m.getCountry(), m.getDefaultCurrency(), m.getStatus().name(),
                    m.getAllowedRedirectOrigins(), m.getCreatedAt(), m.getUpdatedAt());
        }
    }

    public record AdminMerchantView(String merchantId, String businessName, String businessType, String ownerName, String email,
                                    String mobile, String website, String country, String defaultCurrency, String status,
                                    List<String> allowedRedirectOrigins, Instant createdAt, Instant updatedAt, String userEmail) {
        public static AdminMerchantView of(Merchant m, String userEmail) {
            return new AdminMerchantView(m.getMerchantId(), m.getBusinessName(), m.getBusinessType(), m.getOwnerName(), m.getEmail(),
                    m.getMobile(), m.getWebsite(), m.getCountry(), m.getDefaultCurrency(), m.getStatus().name(),
                    m.getAllowedRedirectOrigins(), m.getCreatedAt(), m.getUpdatedAt(), userEmail);
        }
    }

    public record MerchantStats(long total, long active, long pendingVerification, long suspended) {}

    public record AdminUserView(UUID id, String email, String name, String role, String merchantId, Instant createdAt,
                                Instant lastLoginAt, Instant lockedUntil) {
        public static AdminUserView of(PortalUser u) {
            return new AdminUserView(u.getId(), u.getEmail(), u.getName(), u.getRole().name(), u.getMerchantId(),
                    u.getCreatedAt(), u.getLastLoginAt(), u.getLockedUntil());
        }
    }

    public record ApiKeyView(UUID keyId, String type, String mode, String display, String status, Instant createdAt,
                             Instant lastUsedAt, Instant revokedAt) {
        public static ApiKeyView of(ApiKey k) {
            return new ApiKeyView(k.getKeyId(), k.getType().name(), k.getMode(), Dtos.display(k), k.getStatus().name(),
                    k.getCreatedAt(), k.getLastUsedAt(), k.getRevokedAt());
        }
    }

    public static String display(ApiKey k) {
        return k.getType() == Enums.KeyType.PUBLISHABLE ? k.getPublishableValue() : KeyFormats.maskedSecret(k.getLast4());
    }

    public record CreatedApiKey(UUID keyId, String type, String mode, String secret, String display, String status,
                                Instant createdAt, String warning) {}

    public record WebhookView(UUID id, String url, String status, Instant createdAt) {
        public static WebhookView of(WebhookEndpoint w) {
            return new WebhookView(w.getId(), w.getUrl(), w.getStatus().name(), w.getCreatedAt());
        }
    }

    public record CreatedWebhook(UUID id, String url, String status, String signingSecret, Instant createdAt) {}

    public record DevMailView(Long id, String toEmail, String subject, String body, String link, Instant createdAt) {}

    public record AuditView(long id, String actorRole, UUID actorUserId, String merchantId, String action,
                            Map<String, Object> details, String requestId, Instant createdAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VerifyKeyResponse(boolean valid, UUID keyId, String merchantId, String merchantStatus, String keyType) {
        public static VerifyKeyResponse invalid() { return new VerifyKeyResponse(false, null, null, null, null); }
    }

    public record InternalWebhook(UUID id, String url, String signingSecret) {}

    public record InternalMerchant(String merchantId, String businessName, String status, List<String> allowedRedirectOrigins,
                                   List<InternalWebhook> webhookEndpoints) {}
}
