package com.payflow.payment.domain;

import com.payflow.payment.outbox.OutboxWriter;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/**
 * Applies a status change: state-machine check, row update (optimistic version check at flush), history row and
 * outbox rows – all in the caller's single DB transaction.
 */
@Component
public class PaymentTransitions {

    private static final Set<PaymentStatus> EVENT_STATUSES =
            Set.of(PaymentStatus.SUCCEEDED, PaymentStatus.FAILED, PaymentStatus.PENDING, PaymentStatus.CANCELLED);

    private final PaymentRepository payments;
    private final PaymentStatusHistoryRepository history;
    private final OutboxWriter outbox;

    public PaymentTransitions(PaymentRepository payments, PaymentStatusHistoryRepository history, OutboxWriter outbox) {
        this.payments = payments;
        this.history = history;
        this.outbox = outbox;
    }

    /** Persists a brand-new payment with its initial status: (none) → CREATED. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void initialize(Payment p, String reason, String actor, Instant now) {
        p.setStatusInternal(PaymentStatus.CREATED);
        p.setCreatedAt(now);
        p.setUpdatedAt(now);
        payments.saveAndFlush(p);
        history.save(new PaymentStatusHistory(p.getPaymentId(), null, PaymentStatus.CREATED.name(), reason, actor, now));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void transition(Payment p, PaymentStatus to, String reason, String actor) {
        transition(p, to, reason, actor, Instant.now());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void transition(Payment p, PaymentStatus to, String reason, String actor, Instant now) {
        PaymentStatus from = p.statusEnum();
        PaymentStateMachine.assertTransition(from, to);
        p.setStatusInternal(to);
        p.setUpdatedAt(now);
        if (to == PaymentStatus.SUCCEEDED) p.setSucceededAt(now);
        history.save(new PaymentStatusHistory(p.getPaymentId(), from.name(), to.name(), reason, actor, now));
        if (EVENT_STATUSES.contains(to)) {
            outbox.paymentEvent(p, "payment." + to.name().toLowerCase(Locale.ROOT), now);
        }
    }
}
