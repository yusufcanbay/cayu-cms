package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.logging.Log;

import de.cayu.cms.core.form.control.RateLimiter;

/**
 * Guessing passwords and codes is slowed down: per login name (or person, when confirming) {@value #PER_NAME} attempts, per sender
 * {@value #PER_SENDER} attempts in {@link #WINDOW}. A 6-digit code then needs years of guessing. In memory, a restart forgets it — fine
 * for this purpose. Successful attempts count too: they are rare, and so nobody needs to tell them apart.
 */
@ApplicationScoped
public class SignInLimiter {

    static final int PER_NAME = 10;
    static final int PER_SENDER = 30;
    static final Duration WINDOW = Duration.ofMinutes(15);
    static final int MAX_KEYS = 10_000;

    private final Map<String, Deque<Instant>> names = new HashMap<>();
    private final Map<String, Deque<Instant>> senders = new HashMap<>();

    Clock clock = Clock.systemUTC();

    /** Counts the attempt if both limits allow it. */
    public synchronized boolean allow(final String name, final String client) {
        if (this.names.size() >= MAX_KEYS) {
            this.names.clear();
        }
        if (this.senders.size() >= MAX_KEYS) {
            this.senders.clear();
        }
        final Instant now = this.clock.instant();
        final Instant from = now.minus(WINDOW);
        final Deque<Instant> perName = window(this.names, name, from);
        final String sender = RateLimiter.sender(client);
        final Deque<Instant> perSender = window(this.senders, sender, from);
        if (perName.size() >= PER_NAME || perSender.size() >= PER_SENDER) {
            Log.warnf("sign-in attempts limited (too many in %s)", WINDOW);
            return false;
        }
        perName.addLast(now);
        perSender.addLast(now);
        return true;
    }

    /** For tests. */
    public synchronized void reset() {
        this.names.clear();
        this.senders.clear();
    }

    private static Deque<Instant> window(final Map<String, Deque<Instant>> windows, final String key, final Instant from) {
        final Deque<Instant> deque = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        while (!deque.isEmpty() && deque.peekFirst().isBefore(from)) {
            deque.removeFirst();
        }
        return deque;
    }
}
