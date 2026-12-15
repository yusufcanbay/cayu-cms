package de.cayu.cms.core.auth.control;

import java.net.Inet6Address;
import java.net.InetAddress;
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

    /**
     * Requests of one sender in {@link #WINDOW}. A whole school or practice comes through one public address: 30 people signing in on a Monday
     * morning, each a few requests, stay well below it — a flood of several requests per second does not.
     */
    static final int PER_SENDER = 300;
    static final Duration WINDOW = Duration.ofMinutes(10);
    /** IPv6 unique local addresses fc00::/7 (RFC 4193): the first 7 bits of the first byte are 1111 110. */
    private static final int UNIQUE_LOCAL_MASK = 0xFE;
    private static final int UNIQUE_LOCAL_PREFIX = 0xFC;
    /** Senders in the table — bounds the memory. */
    static final int MAX_SENDERS = 10_000;

    private final Map<String, Deque<Instant>> senders = new HashMap<>();

    /** {@link #PER_SENDER}; the tests, which all sign in from one address, set it higher. */
    @ConfigProperty(name = "cayu.auth.requests-per-sender", defaultValue = "" + PER_SENDER)
    int perSender = PER_SENDER;

    /** The time of the requests; tests set their own. */
    Clock clock = Clock.systemUTC();

    /** Counts the request if the sender is below the limit; this machine, the LAN and the VPN are not limited (as with admin-access off). */
    public synchronized boolean allow(final String client) {
        if (privateNetwork(client)) {
            return true;
        }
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

    /** This machine, a LAN (10/8, 172.16/12, 192.168/16, link-local) or an IPv6 network of its own (fc00::/7); no address (a test): not private. */
    static boolean privateNetwork(final String client) {
        if (client == null) {
            return false;
        }
        final InetAddress address;
        try {
            // a literal only, never a name lookup
            address = InetAddress.ofLiteral(client);
        } catch (final IllegalArgumentException notAnAddress) {
            // no address: counted like any sender
            return false;
        }
        final boolean uniqueLocal = address instanceof Inet6Address && (address.getAddress()[0] & UNIQUE_LOCAL_MASK) == UNIQUE_LOCAL_PREFIX;
        return address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress() || uniqueLocal;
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
