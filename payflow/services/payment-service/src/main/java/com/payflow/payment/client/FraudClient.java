package com.payflow.payment.client;

import java.util.List;
import java.util.Map;

/** Fraud assessment port. Implementations must NEVER throw: they fail safe to REVIEW. */
public interface FraudClient {

    String UNAVAILABLE_REASON = "FRAUD_SERVICE_UNAVAILABLE";

    record FraudRequest(String paymentId, String merchantId, String customerRef, long amount, String currency,
                        String paymentMethod, Map<String, Object> features) {}

    record FraudResult(String assessmentId, String decision, Integer riskScore, String riskLevel,
                       List<String> reasonCodes, boolean serviceAvailable) {

        public static FraudResult failSafe() {
            return new FraudResult(null, "REVIEW", null, "UNKNOWN", List.of(UNAVAILABLE_REASON), false);
        }
    }

    FraudResult assess(FraudRequest request);
}
