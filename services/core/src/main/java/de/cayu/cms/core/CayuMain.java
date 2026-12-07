package de.cayu.cms.core;

import java.util.List;

import jakarta.inject.Inject;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import io.quarkus.vertx.VertxContextSupport;

import de.cayu.cms.core.auth.control.RecoveryService;
import de.cayu.cms.core.auth.control.UserService;

/**
 * Normally runs the server. {@code recovery "<name>"} instead prints an emergency invitation link and exits, {@code owner "<name>"} makes
 * that admin the owner (when the owner is gone) — started on the server only (scripts/docker.sh recovery|owner), with the web server
 * switched off.
 */
@QuarkusMain
public class CayuMain implements QuarkusApplication {

    @Inject
    RecoveryService recoveryService;

    @Inject
    UserService userService;

    /** Exit code: done (shell convention). */
    private static final int EXIT_OK = 0;
    /** Exit code: failed, the reason is on stderr (shell convention). */
    private static final int EXIT_FAILED = 1;

    @ConfigProperty(name = "quarkus.webauthn.origins")
    List<String> origins;

    /** How long the emergency link holds — the same setting as every invitation (CAYU_INVITE_DAYS). */
    @ConfigProperty(name = "cayu.invite.validity-days")
    int inviteDays;

    @Override
    public int run(final String... args) throws Exception {
        if (args.length == 0) {
            Quarkus.waitForExit();
            return EXIT_OK;
        }
        final String command = args[0];
        // the name: all words after the command (the shell may have split it)
        final String name = String.join(" ", List.of(args).subList(1, args.length));
        return switch (command) {
            case "recovery" -> this.recovery(name);
            case "owner" -> this.owner(name);
            default -> {
                // any other argument: the server as always
                Quarkus.waitForExit();
                yield EXIT_OK;
            }
        };
    }

    private int owner(final String name) {
        try {
            final String owner = VertxContextSupport.subscribeAndAwait(() -> this.userService.makeOwner(name));
            System.out.println("„" + owner + "“ ist jetzt Inhaber der Website.");
            return EXIT_OK;
        } catch (final Throwable exception) {
            // a command at the terminal (emergency): the message goes to the person there, no server log
            System.err.println("Inhaber nicht geändert: " + exception.getMessage());
            return EXIT_FAILED;
        }
    }

    private int recovery(final String name) {
        try {
            final RecoveryService.Recovery recovery = VertxContextSupport.subscribeAndAwait(() -> this.recoveryService.recover(name));
            final String link = this.origins.getFirst() + "/admin/invite#" + recovery.inviteToken();
            System.out.println();
            System.out.println(recovery.created()
                    ? "Neue Admin-Person „" + recovery.name() + "“ angelegt."
                    : "Notfallzugang für „" + recovery.name() + "“.");
            System.out.println("Link (" + this.inviteDays + " Tage gültig, einmal benutzbar) — öffnen und einen Passkey einrichten:");
            System.out.println(link);
            System.out.println();
            return EXIT_OK;
        } catch (final Throwable exception) {
            // a command at the terminal (emergency access): the message goes to the person there, no server log
            System.err.println("Notfallzugang fehlgeschlagen: " + exception.getMessage());
            return EXIT_FAILED;
        }
    }
}
