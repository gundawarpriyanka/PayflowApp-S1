package com.galaxyhub.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs (reconciler, reservation expiry). Disable with galaxyhub.jobs.enabled=false (tests). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "galaxyhub.jobs", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {}
