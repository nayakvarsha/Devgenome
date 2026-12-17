package com.devgenome.util;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiny sliding-window limiter, keyed by an arbitrary string (we use client IP).
 *
 * The "analyze a link" endpoint is public and each call can trigger git clones
 * and static analysis, so without a limit anyone could point it at huge repos
 * in a loop. This is in-memory, so it resets on restart and is per-instance —
 * fine for a single-node demo; use Redis/bucket4j if you scale out.
 */
@Component
public class SimpleRateLimiter {

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    /** Returns true and records the hit if under the limit; false if the caller must wait. */
    public boolean tryAcquire(String key, int maxHits, Duration window) {
        long now = System.currentTimeMillis();
        long cutoff = now - window.toMillis();

        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < cutoff) {
                q.pollFirst();
            }
            if (q.size() >= maxHits) {
                return false;
            }
            q.addLast(now);
        }

        // Opportunistic cleanup so the map can't grow forever with one-off IPs.
        if (hits.size() > 10_000) {
            hits.entrySet().removeIf(e -> {
                synchronized (e.getValue()) {
                    return e.getValue().isEmpty() || e.getValue().peekLast() < cutoff;
                }
            });
        }
        return true;
    }
}
