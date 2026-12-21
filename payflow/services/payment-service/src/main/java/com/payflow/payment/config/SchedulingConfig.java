package com.payflow.payment.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs (expiry, reconciler, outbox relay). Disable with payflow.scheduling.enabled=false (tests do). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "payflow.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
