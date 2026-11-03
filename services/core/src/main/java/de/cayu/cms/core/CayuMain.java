package de.cayu.cms.core;

import java.util.List;

import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.auth.control.RecoveryService;

/**
 * Normally runs the server. {@code recovery "<name>"} instead prints an emergency invitation link and exits —
 * started on the server only (scripts/docker.sh recovery), with the web server switched off.
 */
@QuarkusMain
public class CayuMain implements QuarkusApplication {

    @Inject
    RecoveryService recoveryService;

    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    @Override
    public int run(final String... args) throws Exception {
        if (args.length > 0 && "recovery".equals(args[0])) {
            return this.recovery(args.length > 1 ? String.join(" ", List.of(args).subList(1, args.length)) : "");
        }
        Quarkus.waitForExit();
        return 0;
    }

    private int recovery(final String name) {
        try {
            final RecoveryService.Recovery recovery = VertxContextSupport.subscribeAndAwait(() -> this.recoveryService.recover(name));
            final String link = this.origins.getFirst() + "/admin/invite#" + recovery.inviteToken();
            System.out.println();
            System.out.println(recovery.created()
                    ? "Neue Admin-Person „" + recovery.name() + "“ angelegt."
                    : "Notfallzugang für „" + recovery.name() + "“.");
            System.out.println("Link (7 Tage gültig, einmal benutzbar) — öffnen und einen Passkey einrichten:");
            System.out.println(link);
            System.out.println();
            return 0;
        } catch (final Throwable exception) {
            // a command at the terminal (emergency access): the message goes to the person there, no server log
            System.err.println("Notfallzugang fehlgeschlagen: " + exception.getMessage());
            return 1;
        }
    }
}
