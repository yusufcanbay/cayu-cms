package de.cayu.cms.core.form.control;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;

/**
 * Sliding-window limits in memory, only for forms that exist (the caller looks the form up first): per sender and form (5 per 10
 * minutes), per form (30 per hour) and for the whole website (100 per hour) — so a spam wave can never send hundreds of mails, from
 * however many addresses. Resets on restart, which is fine for this purpose.
 * <p>
 * Only the senders are forgotten when there are too many (a flood of new addresses): the limits of the forms and of the website are
 * never cleared — they are the ones that hold. An IPv6 sender counts per /64 network: one connection has billions of addresses in it.
 */
@ApplicationScoped
public class RateLimiter {

    static final int PER_CLIENT = 5;
    static final Duration CLIENT_WINDOW = Duration.ofMinutes(10);
    static final int PER_FORM = 30;
    static final Duration FORM_WINDOW = Duration.ofHours(1);
    static final int PER_SITE = 100;
    static final Duration SITE_WINDOW = Duration.ofHours(1);
    static final int MAX_CLIENTS = 10_000;
    /** The network part of an IPv6 address: the first 64 bits. */
    private static final int IPV6_NETWORK_BYTES = 8;

    private final Map<String, Deque<Instant>> clients = new HashMap<>();
    private final Map<String, Deque<Instant>> forms = new HashMap<>();
    private final Deque<Instant> site = new ArrayDeque<>();

    /** The time of the attempts; tests set their own. */
    Clock clock = Clock.systemUTC();

    /** Counts the attempt if all three limits allow it. */
    public synchronized boolean allow(final String formId, final String client) {
        if (this.clients.size() >= MAX_CLIENTS) {
            this.clients.clear();
        }
        final Instant now = this.clock.instant();
        final Deque<Instant> perClient = window(this.clients, formId + " " + sender(client), now.minus(CLIENT_WINDOW));
        final Deque<Instant> perForm = window(this.forms, formId, now.minus(FORM_WINDOW));
        trim(this.site, now.minus(SITE_WINDOW));
        if (perClient.size() >= PER_CLIENT || perForm.size() >= PER_FORM || this.site.size() >= PER_SITE) {
            return false;
        }
        perClient.addLast(now);
        perForm.addLast(now);
        this.site.addLast(now);
        return true;
    }

    /** For tests. */
    public synchronized void reset() {
        this.clients.clear();
        this.forms.clear();
        this.site.clear();
    }

    /** Who counts as one sender: an IPv4 address, or the /64 network of an IPv6 address. */
    public static String sender(final String client) {
        if (client == null) {
            return "";
        }
        final InetAddress address;
        try {
            // a literal only, never a name lookup
            address = InetAddress.ofLiteral(client);
        } catch (final IllegalArgumentException notAnAddress) {
            // no address (a test, a proxy that sends something else): the text itself is the sender
            return client;
        }
        if (address instanceof Inet6Address) {
            final byte[] network = Arrays.copyOf(address.getAddress(), IPV6_NETWORK_BYTES);
            return HexFormat.of().formatHex(network) + "::/64";
        }
        return address.getHostAddress();
    }

    private static Deque<Instant> window(final Map<String, Deque<Instant>> windows, final String key, final Instant from) {
        final Deque<Instant> deque = windows.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        trim(deque, from);
        return deque;
    }

    private static void trim(final Deque<Instant> deque, final Instant from) {
        while (!deque.isEmpty() && deque.peekFirst().isBefore(from)) {
            deque.removeFirst();
        }
    }
}
