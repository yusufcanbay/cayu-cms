package de.cayu.cms.core.auth.control;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

import org.eclipse.microprofile.config.inject.ConfigProperty;

import de.cayu.cms.core.form.control.RateLimiter;

/**
 * Requests to signing in, inviting and passkeys — the admin's ways that answer without a session — per sender: {@value #PER_SENDER} in
 * {@link #WINDOW}. Guards against load (each makes a challenge, reads the database, hashes a password), not against guessing: that is
 * {@link SignInLimiter}'s job. A real person needs a handful: a passkey sign-in is two requests, an invitation about five.
 * <p>
 * In memory, a restart forgets it. A flood of new senders clears the table: the limit is about load from one address, and against many
 * addresses no limit per address helps anyway.
 */
@ApplicationScoped
public class AuthRequestLimiter {

    /** Requests of one sender in {@link #WINDOW} — ten times what an invitation needs, so retrying people never meet it. */
    static final int PER_SENDER = 60;
    static final Duration WINDOW = Duration.ofMinutes(10);
    /** Senders in the table — bounds the memory. */
    static final int MAX_SENDERS = 10_000;

    private final Map<String, Deque<Instant>> senders = new HashMap<>();

    /** {@link #PER_SENDER}; the tests, which all sign in from one address, set it higher. */
    @ConfigProperty(name = "cayu.auth.requests-per-sender", defaultValue = "" + PER_SENDER)
    int perSender = PER_SENDER;

    /** The time of the requests; tests set their own. */
    Clock clock = Clock.systemUTC();

    /** Counts the request if the sender is below the limit. */
    public synchronized boolean allow(final String client) {
        final String sender = RateLimiter.sender(client);
        if (this.senders.size() >= MAX_SENDERS && !this.senders.containsKey(sender)) {
            this.senders.clear();
        }
        final Instant now = this.clock.instant();
        final Instant from = now.minus(WINDOW);
        final Deque<Instant> requests = this.senders.computeIfAbsent(sender, ignored -> new ArrayDeque<>());
        while (!requests.isEmpty() && requests.peekFirst().isBefore(from)) {
            requests.removeFirst();
        }
        if (requests.size() >= this.perSender) {
            return false;
        }
        requests.addLast(now);
        return true;
    }

    /** For tests. */
    public synchronized void reset() {
        this.senders.clear();
    }

    /** For tests: a small limit to reach it quickly, then back to the one of the test profile. */
    public synchronized void limit(final int requestsPerSender) {
        this.perSender = requestsPerSender;
    }
}
