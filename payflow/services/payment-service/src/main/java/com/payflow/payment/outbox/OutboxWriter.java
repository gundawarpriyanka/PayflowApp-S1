package com.payflow.payment.outbox;

import com.payflow.payment.domain.OutboxEvent;
import com.payflow.payment.domain.OutboxEventRepository;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.service.PaymentViews;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Writes outbox rows inside the caller's transaction (MANDATORY), so the event exists if and only if the payment
 * change committed. Envelope: {event_id, type, created_at, data:{payment}}.
 */
@Component
public class OutboxWriter {

    public static final String ANALYTICS = "ANALYTICS";
    public static final String LEDGER = "LEDGER";
    public static final String WEBHOOK = "WEBHOOK";

    private final OutboxEventRepository repo;
    private final PaymentViews views;
    private final JsonMapper json;

    public OutboxWriter(OutboxEventRepository repo, PaymentViews views, JsonMapper json) {
        this.repo = repo;
        this.views = views;
        this.json = json;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void paymentEvent(Payment p, String type, Instant now) {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("event_id", eventId.toString());
        envelope.put("type", type);
        envelope.put("created_at", PaymentViews.ts(now));
        envelope.put("data", Map.of("payment", views.payment(p)));
        String envelopeJson = json.writeValueAsString(envelope);

        repo.save(new OutboxEvent(eventId, type, ANALYTICS, null, p.getMerchantId(), p.getPaymentId(), envelopeJson, now));

        if ("payment.succeeded".equals(type)) {
            Map<String, Object> credit = new LinkedHashMap<>();
            credit.put("event_id", eventId.toString());
            credit.put("payment_id", p.getPaymentId());
            credit.put("merchant_id", p.getMerchantId());
            credit.put("amount", p.getAmount());
            credit.put("currency", p.getCurrency());
            credit.put("hold", "REVIEW".equals(p.getFraudDecision()));
            repo.save(new OutboxEvent(eventId, type, LEDGER, null, p.getMerchantId(), p.getPaymentId(),
                    json.writeValueAsString(credit), now));
        }
        if (!"payment.created".equals(type)) {
            // One fan-out row; the relay expands it into one row per ACTIVE merchant webhook endpoint.
            repo.save(new OutboxEvent(eventId, type, WEBHOOK, null, p.getMerchantId(), p.getPaymentId(), envelopeJson, now));
        }
    }
}
