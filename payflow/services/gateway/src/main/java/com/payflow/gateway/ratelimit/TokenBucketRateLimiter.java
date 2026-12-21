package com.payflow.gateway.ratelimit;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory token bucket per key: {@code capacity} tokens, refilled continuously at capacity per minute.
 * Single-instance only (Stage I); a shared store (Redis) would be needed for multiple gateway replicas.
 */
public class TokenBucketRateLimiter {

    public record Result(boolean allowed, long retryAfterSeconds) {}

    private static final long MINUTE_NANOS = 60_000_000_000L;
    private static final int MAX_KEYS = 100_000;

    private final int capacity;
    private final double tokensPerNano;
    private final LongSupplier nanoClock;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(int perMinute, LongSupplier nanoClock) {
        if (perMinute <= 0) throw new IllegalArgumentException("perMinute must be > 0");
        this.capacity = perMinute;
        this.tokensPerNano = perMinute / (double) MINUTE_NANOS;
        this.nanoClock = nanoClock;
    }

    public int capacity() { return capacity; }

    public Result tryAcquire(String key) {
        long now = nanoClock.getAsLong();
        if (buckets.size() > MAX_KEYS) evictIdle(now);
        Bucket b = buckets.computeIfAbsent(key, k -> new Bucket(capacity, now));
        synchronized (b) {
            b.refill(now, capacity, tokensPerNano);
            if (b.tokens >= 1.0) {
                b.tokens -= 1.0;
                return new Result(true, 0);
            }
            long waitNanos = (long) Math.ceil((1.0 - b.tokens) / tokensPerNano);
            return new Result(false, Math.max(1, (waitNanos + 999_999_999L) / 1_000_000_000L));
        }
    }

    int trackedKeys() { return buckets.size(); }

    private void evictIdle(long now) {
        buckets.entrySet().removeIf(e -> now - e.getValue().lastRefill > MINUTE_NANOS);
    }

    private static final class Bucket {
        double tokens;
        long lastRefill;

        Bucket(int capacity, long now) { this.tokens = capacity; this.lastRefill = now; }

        void refill(long now, int capacity, double perNano) {
            long elapsed = now - lastRefill;
            if (elapsed > 0) {
                tokens = Math.min(capacity, tokens + elapsed * perNano);
                lastRefill = now;
            }
        }
    }
}
