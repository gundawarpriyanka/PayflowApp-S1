package com.payflow.payment.client;

import com.payflow.payment.config.HttpClients;
import com.payflow.payment.config.PaymentSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Calls fraud-service {@code POST /internal/v1/assessments} with a read timeout of FRAUD_TIMEOUT_SECONDS (default 10 s).
 * FAIL-SAFE: unreachable / 5xx / timeout / garbage → decision REVIEW, risk UNKNOWN, reason FRAUD_SERVICE_UNAVAILABLE.
 * The payment continues, and its ledger credit goes on HOLD. Never silently ALLOW because analysis failed.
 */
@Component
public class HttpFraudClient implements FraudClient {

    private static final Logger log = LoggerFactory.getLogger(HttpFraudClient.class);
    private static final Set<String> DECISIONS = Set.of("ALLOW", "REVIEW", "BLOCK");

    private final PaymentSettings settings;
    private final JsonMapper json;
    private final RestClient http;

    public HttpFraudClient(PaymentSettings settings, JsonMapper json) {
        this.settings = settings;
        this.json = json;
        Duration timeout = settings.fraudTimeout();
        this.http = HttpClients.restClient(timeout.compareTo(Duration.ofSeconds(2)) < 0 ? timeout : Duration.ofSeconds(2), timeout);
    }

    @Override
    @SuppressWarnings("unchecked")
    public FraudResult assess(FraudRequest r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("payment_id", r.paymentId());
        body.put("merchant_id", r.merchantId());
        body.put("customer_ref", r.customerRef());
        body.put("amount", r.amount());
        body.put("currency", r.currency());
        body.put("payment_method", r.paymentMethod());
        body.put("features", r.features());
        long start = System.nanoTime();
        try {
            String response = http.post()
                    .uri(settings.fraudServiceUrl() + "/internal/v1/assessments")
                    .header("X-Internal-Token", settings.internalToken())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(body))
                    .retrieve()
                    .body(String.class);
            Map<String, Object> m = json.readValue(response, Map.class);
            String decision = m.get("decision") == null ? null : m.get("decision").toString();
            if (decision == null || !DECISIONS.contains(decision)) {
                log.warn("Fraud service returned an invalid decision for {} – failing safe to REVIEW", r.paymentId());
                return FraudResult.failSafe();
            }
            List<String> reasons = new ArrayList<>();
            if (m.get("reason_codes") instanceof List<?> l) for (Object o : l) reasons.add(String.valueOf(o));
            Integer score = m.get("risk_score") instanceof Number n ? n.intValue() : null;
            String level = m.get("risk_level") == null ? null : m.get("risk_level").toString();
            String id = m.get("assessment_id") == null ? null : m.get("assessment_id").toString();
            log.info("Fraud assessment payment={} decision={} risk_level={} score={} in {}ms",
                    r.paymentId(), decision, level, score, (System.nanoTime() - start) / 1_000_000);
            return new FraudResult(id, decision, score, level, List.copyOf(reasons), true);
        } catch (Exception e) {
            log.warn("Fraud service unavailable for payment {} ({}: {}) after {}ms – FAIL-SAFE decision REVIEW",
                    r.paymentId(), e.getClass().getSimpleName(), e.getMessage(), (System.nanoTime() - start) / 1_000_000);
            return FraudResult.failSafe();
        }
    }
}
