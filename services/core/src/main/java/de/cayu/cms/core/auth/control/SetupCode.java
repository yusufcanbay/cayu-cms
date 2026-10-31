package de.cayu.cms.core.auth.control;

import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.vertx.VertxContextSupport;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * As long as no admin can sign in, a setup code is written to the server log at startup — whoever has access to the
 * server creates an admin with it. Once an admin has set up a passkey, the code is gone.
 */
@ApplicationScoped
public class SetupCode {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 16;
    private final SecureRandom random = new SecureRandom();
    private volatile String code;

    @Inject
    AppUserRepository appUserRepository;

    void onStart(@Observes final StartupEvent event) {
        try {
            final long admins = VertxContextSupport.subscribeAndAwait(
                    () -> Panache.withSession(() -> this.appUserRepository.countAdminsWithPasskey()));
            if (admins == 0) {
                this.code = this.generate();
                Log.warnf("""

                        ╔══════════════════════════════════════════════════════════╗
                          CaYu CMS einrichten: /admin öffnen, Einrichtungs-Code:
                          %s
                        ╚══════════════════════════════════════════════════════════╝""", this.code);
            }
        } catch (final Throwable exception) {
            Log.error("setup code could not be created", exception);
        }
    }

    /** The code while setup is open, else null. */
    public String current() {
        return this.code;
    }

    public boolean matches(final String given) {
        final String current = this.code;
        return current != null && given != null
                && MessageDigest.isEqual(current.getBytes(StandardCharsets.UTF_8),
                given.strip().toUpperCase().replace("-", "").getBytes(StandardCharsets.UTF_8));
    }

    /** After an admin has set up a passkey. */
    public void close() {
        this.code = null;
    }

    private String generate() {
        final StringBuilder builder = new StringBuilder(LENGTH);
        for (int position = 0; position < LENGTH; position++) {
            builder.append(ALPHABET.charAt(this.random.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }
}
