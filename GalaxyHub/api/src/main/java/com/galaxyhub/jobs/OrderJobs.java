package com.galaxyhub.jobs;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.galaxyhub.config.GalaxyHubProperties;
import com.galaxyhub.order.OrderService;

/** Reconciler + reservation expiry. Disabled with galaxyhub.jobs.enabled=false. */
@Component
@ConditionalOnProperty(prefix = "galaxyhub.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class OrderJobs {
    private static final Logger log = LoggerFactory.getLogger(OrderJobs.class);
    private final OrderService orders;
    private final Duration syncAfter;

    public OrderJobs(OrderService orders, GalaxyHubProperties props) {
        this.orders = orders;
        long s = props.jobs() == null || props.jobs().syncAfterSeconds() <= 0 ? 60 : props.jobs().syncAfterSeconds();
        this.syncAfter = Duration.ofSeconds(s);
    }

    @Scheduled(initialDelayString = "15000", fixedDelayString = "${galaxyhub.jobs.reconcile-interval-ms:30000}")
    public void run() {
        try {
            int expired = orders.expireReservations();
            int synced = orders.reconcilePending(syncAfter);
            if (expired > 0 || synced > 0) log.info("Reconciler: synced {} pending order(s), expired {}", synced, expired);
        } catch (RuntimeException e) {
            log.warn("Reconciler run failed: {}", e.toString());
        }
    }
}
