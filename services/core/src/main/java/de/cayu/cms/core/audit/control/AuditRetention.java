package de.cayu.cms.core.audit.control;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.hibernate.reactive.panache.common.WithTransaction;
import io.quarkus.logging.Log;
import io.quarkus.scheduler.Scheduled;
import io.smallrye.mutiny.Uni;

/**
 * The log names people, so it is kept only as long as needed (GDPR): entries older than a year are deleted once a
 * day — first a minute after the start, so a server that runs only now and then still cleans up.
 */
@ApplicationScoped
public class AuditRetention {

    static final Duration KEEP = Duration.ofDays(365);

    @Inject
    AuditEventRepository auditEventRepository;

    @Scheduled(every = "24h", delay = 1, delayUnit = TimeUnit.MINUTES)
    Uni<Void> deleteOld() {
        return this.deleteOlderThan(Instant.now().minus(KEEP))
                .invoke(deleted -> {
                    if (deleted > 0) {
                        Log.infof("log: %d entries older than %d days deleted", deleted, KEEP.toDays());
                    }
                })
                .replaceWithVoid();
    }

    @WithTransaction
    Uni<Long> deleteOlderThan(final Instant limit) {
        return this.auditEventRepository.deleteOlderThan(limit);
    }
}
