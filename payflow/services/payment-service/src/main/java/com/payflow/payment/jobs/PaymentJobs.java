package com.payflow.payment.jobs;

import com.payflow.payment.config.PaymentSettings;
import com.payflow.payment.domain.Payment;
import com.payflow.payment.domain.PaymentAttempt;
import com.payflow.payment.domain.PaymentAttemptRepository;
import com.payflow.payment.domain.PaymentRepository;
import com.payflow.payment.domain.PaymentStatus;
import com.payflow.payment.domain.PaymentTransitions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

/**
 * Scheduled jobs (only active when payflow.scheduling.enabled=true):
 * <ul>
 *   <li>expiry (every 30 s): REQUIRES_PAYMENT_METHOD past expires_at → CANCELLED (EXPIRED)</li>
 *   <li>reconciler (every 10 s): PENDING older than PENDING_RESOLVE_SECONDS → SUCCEEDED (simulated PENDING) or
 *       FAILED PROCESSOR_TIMEOUT (simulated TIMEOUT); PROCESSING stuck for minutes (crash mid-confirm) → FAILED</li>
 * </ul>
 * Each payment is handled in its own transaction; races with other writers are caught by optimistic locking.
 */
@Component
public class PaymentJobs {

    private static final Logger log = LoggerFactory.getLogger(PaymentJobs.class);
    private static final int BATCH = 100;

    private final PaymentRepository payments;
    private final PaymentAttemptRepository attempts;
    private final PaymentTransitions transitions;
    private final PaymentSettings settings;
    private final TransactionTemplate tx;

    public PaymentJobs(PaymentRepository payments, PaymentAttemptRepository attempts, PaymentTransitions transitions,
                       PaymentSettings settings, PlatformTransactionManager txManager) {
        this.payments = payments;
        this.attempts = attempts;
        this.transitions = transitions;
        this.settings = settings;
        this.tx = new TransactionTemplate(txManager);
    }

    @Scheduled(fixedDelayString = "${payflow.jobs.expiry-interval-ms:30000}", initialDelay = 5000)
    public void scheduledExpiry() {
        safely("expiry", this::expireOverdue);
    }

    @Scheduled(fixedDelayString = "${payflow.jobs.reconciler-interval-ms:10000}", initialDelay = 5000)
    public void scheduledReconcile() {
        safely("reconciler", this::reconcilePending);
    }

    /** @return number of payments expired */
    public int expireOverdue() {
        List<String> ids = payments.findIdsByStatusAndExpiresAtBefore(PaymentStatus.REQUIRES_PAYMENT_METHOD.name(), Instant.now(), PageRequest.of(0, BATCH));
        int done = 0;
        for (String id : ids) {
            try {
                Boolean ok = tx.execute(s -> {
                    Payment p = payments.findById(id).orElse(null);
                    Instant now = Instant.now();
                    if (p == null || p.statusEnum() != PaymentStatus.REQUIRES_PAYMENT_METHOD || p.getExpiresAt().isAfter(now)) return false;
                    p.setCancellationReason("EXPIRED");
                    transitions.transition(p, PaymentStatus.CANCELLED, "Checkout session expired", "SYSTEM", now);
                    return true;
                });
                if (Boolean.TRUE.equals(ok)) done++;
            } catch (Exception e) {
                log.info("Expiry skipped {}: {}", id, e.getClass().getSimpleName());
            }
        }
        if (done > 0) log.info("Expiry job cancelled {} payment(s)", done);
        return done;
    }

    /** @return number of payments resolved */
    public int reconcilePending() {
        Instant cutoff = Instant.now().minus(settings.pendingResolve());
        int done = 0;
        for (String id : payments.findIdsByStatusAndUpdatedAtBefore(PaymentStatus.PENDING.name(), cutoff, PageRequest.of(0, BATCH))) {
            try {
                Boolean ok = tx.execute(s -> resolvePending(id, cutoff));
                if (Boolean.TRUE.equals(ok)) done++;
            } catch (Exception e) {
                log.info("Reconcile skipped {}: {}", id, e.getClass().getSimpleName());
            }
        }
        Instant stuckCutoff = Instant.now().minus(settings.stuckProcessing());
        for (String id : payments.findIdsByStatusAndUpdatedAtBefore(PaymentStatus.PROCESSING.name(), stuckCutoff, PageRequest.of(0, BATCH))) {
            try {
                Boolean ok = tx.execute(s -> {
                    Payment p = payments.findById(id).orElse(null);
                    if (p == null || p.statusEnum() != PaymentStatus.PROCESSING || p.getUpdatedAt().isAfter(stuckCutoff)) return false;
                    p.setFailureCode("PROCESSING_TIMEOUT");
                    p.setFailureMessage("The payment could not be completed. No money was taken.");
                    transitions.transition(p, PaymentStatus.FAILED, "Stuck in PROCESSING; failed by reconciler", "RECONCILER", Instant.now());
                    return true;
                });
                if (Boolean.TRUE.equals(ok)) done++;
            } catch (Exception e) {
                log.info("Reconcile (processing) skipped {}: {}", id, e.getClass().getSimpleName());
            }
        }
        if (done > 0) log.info("Reconciler resolved {} payment(s)", done);
        return done;
    }

    private boolean resolvePending(String id, Instant cutoff) {
        Payment p = payments.findById(id).orElse(null);
        if (p == null || p.statusEnum() != PaymentStatus.PENDING || p.getUpdatedAt().isAfter(cutoff)) return false;
        PaymentAttempt a = attempts.findByPaymentIdOrderByCreatedAtAsc(id).stream()
                .filter(x -> "PENDING".equals(x.getStatus()))
                .max(Comparator.comparing(PaymentAttempt::getCreatedAt)).orElse(null);
        Instant now = Instant.now();
        boolean success = a != null && "PENDING".equals(a.getSimulatedOutcome());
        if (success) {
            p.setFraudStatus("REVIEW".equals(p.getFraudDecision()) ? "HELD" : "NONE");
            transitions.transition(p, PaymentStatus.SUCCEEDED, "Processor confirmed payment", "RECONCILER", now);
        } else {
            p.setFailureCode("PROCESSOR_TIMEOUT");
            p.setFailureMessage("The bank did not confirm the payment in time. No money was taken.");
            transitions.transition(p, PaymentStatus.FAILED, "Processor timeout", "RECONCILER", now);
        }
        if (a != null) {
            a.setStatus(success ? "SUCCEEDED" : "FAILED");
            a.setFailureCode(success ? null : "PROCESSOR_TIMEOUT");
            a.setCompletedAt(now);
        }
        return true;
    }

    private void safely(String name, Runnable r) {
        try {
            r.run();
        } catch (Exception e) {
            log.error("{} job failed: {}", name, e.toString());
        }
    }
}
