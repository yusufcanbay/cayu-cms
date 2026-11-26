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
 * Guessing passwords and codes is slowed down, in {@link #WINDOW}: one sender gets {@value #PER_NAME_AND_SENDER} attempts per login name
 * (or person, when confirming) and {@value #PER_SENDER} in all; one name gets {@value #PER_NAME} from all senders together. So a stranger
 * who knows the name only locks out themselves — keeping the person out takes many addresses — and a 6-digit code still needs a long time of
 * guessing even with many addresses. In memory, a restart forgets it — fine for this purpose. Successful attempts count too: they are
 * rare, and so nobody needs to tell them apart.
 * <p>
 * A refused attempt adds nothing, so a flood of made-up names cannot push out the counters of a real one. Full tables are never emptied
 * either (that would reset every counter): expired entries go, and if the table is still full, new keys are refused until some expire.
 */
@ApplicationScoped
public class SignInLimiter {

    /** Attempts of one sender for one name — the one who guesses. */
    static final int PER_NAME_AND_SENDER = 10;
    /** Attempts for one name from all senders — guessing from many addresses; high enough that one stranger cannot lock it. */
    static final int PER_NAME = 100;
    /** Attempts of one sender in all — trying many names. */
    static final int PER_SENDER = 30;
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** Keys per table — bounds the memory. */
    static final int MAX_KEYS = 10_000;

    /** Between login name and sender in a key; neither contains it (names are trimmed text, senders addresses). */
    private static final String KEY_SEPARATOR = "\n";

    private final Map<String, Deque<Instant>> names = new HashMap<>();
    private final Map<String, Deque<Instant>> namesAndSenders = new HashMap<>();
    private final Map<String, Deque<Instant>> senders = new HashMap<>();

    Clock clock = Clock.systemUTC();

    /** Counts the attempt if all limits allow it. */
    public synchronized boolean allow(final String name, final String client) {
        final Instant now = this.clock.instant();
        final Instant from = now.minus(WINDOW);
        final String sender = RateLimiter.sender(client);
        final String nameAndSender = name + KEY_SEPARATOR + sender;
        final boolean allowed = below(this.names, name, from, PER_NAME)
                && below(this.namesAndSenders, nameAndSender, from, PER_NAME_AND_SENDER)
                && below(this.senders, sender, from, PER_SENDER)
                && room(this.names, name, from)
                && room(this.namesAndSenders, nameAndSender, from)
                && room(this.senders, sender, from);
        if (!allowed) {
            Log.warnf("sign-in attempts limited (too many in %s)", WINDOW);
            return false;
        }
        count(this.names, name, now);
        count(this.namesAndSenders, nameAndSender, now);
        count(this.senders, sender, now);
        return true;
    }

    /** For tests. */
    public synchronized void reset() {
        this.names.clear();
        this.namesAndSenders.clear();
        this.senders.clear();
    }

    /** Fewer than {@code limit} attempts since {@code from}; never adds a key. */
    private static boolean below(final Map<String, Deque<Instant>> windows, final String key, final Instant from, final int limit) {
        final Deque<Instant> deque = windows.get(key);
        if (deque == null) {
            return true;
        }
        prune(deque, from);
        return deque.size() < limit;
    }

    /** A known key, or space for a new one once expired keys are gone. */
    private static boolean room(final Map<String, Deque<Instant>> windows, final String key, final Instant from) {
        if (windows.containsKey(key) || windows.size() < MAX_KEYS) {
            return true;
        }
        windows.values().removeIf(deque -> {
            prune(deque, from);
            return deque.isEmpty();
        });
        return windows.size() < MAX_KEYS;
    }

    private static void count(final Map<String, Deque<Instant>> windows, final String key, final Instant now) {
        windows.computeIfAbsent(key, ignored -> new ArrayDeque<>()).addLast(now);
    }

    private static void prune(final Deque<Instant> deque, final Instant from) {
        while (!deque.isEmpty() && deque.peekFirst().isBefore(from)) {
            deque.removeFirst();
        }
    }
}
