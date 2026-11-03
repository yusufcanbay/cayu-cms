package de.cayu.cms.core.form.control;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Sliding-window limits in memory: per client IP and form (5 per 10 minutes) and per form overall (30 per hour) —
 * so a spam wave can never send hundreds of mails. Resets on restart, which is fine for this purpose.
 */
@ApplicationScoped
public class RateLimiter {

    static final int PER_CLIENT = 5;
    static final Duration CLIENT_WINDOW = Duration.ofMinutes(10);
    static final int PER_FORM = 30;
    static final Duration FORM_WINDOW = Duration.ofHours(1);
    private static final int MAX_KEYS = 10_000;

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /** Counts the attempt if both limits allow it. */
    public boolean allow(final String formId, final String client) {
        if (this.hits.size() > MAX_KEYS) {
            this.hits.clear();
        }
        final Instant now = Instant.now();
        synchronized (this) {
            final Deque<Instant> perClient = this.window("c:" + formId + ":" + client, now.minus(CLIENT_WINDOW));
            final Deque<Instant> perForm = this.window("f:" + formId, now.minus(FORM_WINDOW));
            if (perClient.size() >= PER_CLIENT || perForm.size() >= PER_FORM) {
                return false;
            }
            perClient.addLast(now);
            perForm.addLast(now);
            return true;
        }
    }

    /** For tests. */
    public void reset() {
        this.hits.clear();
    }

    private Deque<Instant> window(final String key, final Instant from) {
        final Deque<Instant> deque = this.hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        while (!deque.isEmpty() && deque.peekFirst().isBefore(from)) {
            deque.removeFirst();
        }
        return deque;
    }
}
