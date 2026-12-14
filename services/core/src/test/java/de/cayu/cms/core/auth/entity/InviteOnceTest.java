package de.cayu.cms.core.auth.entity;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.OptimisticLockException;
import jakarta.inject.Inject;

import org.hibernate.StaleStateException;
import org.junit.jupiter.api.Test;
import io.quarkus.hibernate.reactive.panache.Panache;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.vertx.VertxContextSupport;
import org.hibernate.reactive.mutiny.Mutiny;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An invitation is used once — also when two requests redeem it at the same moment: both read it unused, the first marks it used, the second fails on the version
 * (and its transaction, with the passkey it stored, is rolled back).
 */
@QuarkusTest
class InviteOnceTest {

    @Inject
    Mutiny.SessionFactory sessions;

    @Test
    void theSecondOfTwoRedemptionsAtOnceFails() throws Throwable {
        final String hash = UUID.randomUUID().toString().replace("-", "");
        final AppUser user = new AppUser();
        user.setName("Einladung " + hash.substring(0, 6));
        user.setMainRole(Role.EDITOR);
        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.persist(user).chain(() -> session.persist(Invite.of(hash, user, Instant.now().plus(1, ChronoUnit.HOURS)))))));

        // two requests read the invitation, both see it unused
        final Invite first = this.read(hash);
        final Invite second = this.read(hash);
        assertThat(first.isUsable()).isTrue();
        assertThat(second.isUsable()).isTrue();

        first.markUsed();
        this.save(first);
        second.markUsed();
        assertThatThrownBy(() -> this.save(second)).isInstanceOfAny(OptimisticLockException.class, StaleStateException.class);
        assertThat(this.read(hash).isUsable()).isFalse();

        VertxContextSupport.subscribeAndAwait(() -> Panache.withTransaction(() -> Panache.getSession()
                .flatMap(session -> session.find(AppUser.class, user.getId()).call(session::remove))));
    }

    private Invite read(final String hash) throws Throwable {
        return VertxContextSupport.subscribeAndAwait(() -> Panache.withSession(() -> Panache.getSession()
                .flatMap(session -> session.find(Invite.class, hash).call(invite -> session.fetch(invite.getUser())))));
    }

    private void save(final Invite invite) throws Throwable {
        // stateless update: checks the version like the redeeming transaction does (merge of a detached row trips Hibernate Reactive 4's validation listener)
        VertxContextSupport.subscribeAndAwait(() -> this.sessions.withStatelessTransaction(session -> session.update(invite)));
    }
}
