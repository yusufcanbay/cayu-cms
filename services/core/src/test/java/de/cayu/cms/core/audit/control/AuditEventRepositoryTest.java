package de.cayu.cms.core.audit.control;

import java.time.Duration;
import java.time.Instant;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;

import de.cayu.cms.core.audit.entity.AuditAction;
import de.cayu.cms.core.audit.entity.AuditEntity;
import de.cayu.cms.core.audit.entity.AuditEvent;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class AuditEventRepositoryTest {

    @Inject
    AuditEventRepository auditEventRepository;

    @Inject
    AuditRetention auditRetention;

    @Test
    @RunOnVertxContext
    void findByEntityReturnsNewestFirst(final TransactionalUniAsserter asserter) {
        asserter.execute(() -> this.auditEventRepository.persist(AuditEvent.of(AuditAction.CREATED, AuditEntity.PAGE, "p-1", null)));
        asserter.execute(() -> this.auditEventRepository.persist(AuditEvent.of(AuditAction.PUBLISHED, AuditEntity.PAGE, "p-1", null)));
        asserter.execute(() -> this.auditEventRepository.persist(AuditEvent.of(AuditAction.CREATED, AuditEntity.PAGE, "p-2", null)));
        asserter.assertThat(() -> this.auditEventRepository.findByEntity(AuditEntity.PAGE, "p-1"), events -> {
            assertThat(events).extracting(AuditEvent::getAction).containsExactly(AuditAction.PUBLISHED, AuditAction.CREATED);
            assertThat(events.get(0).getOccurredAt()).isNotNull();
        });
    }

    @Test
    @RunOnVertxContext
    void entriesOlderThanAYearAreDeleted(final TransactionalUniAsserter asserter) {
        asserter.execute(() -> this.auditEventRepository.persist(AuditEvent.of(AuditAction.CREATED, AuditEntity.PAGE, "alt-1", null)));
        asserter.execute(() -> this.auditEventRepository.persist(AuditEvent.of(AuditAction.CREATED, AuditEntity.PAGE, "neu-1", null)));
        asserter.execute(() -> this.auditEventRepository.update("occurredAt = ?1 where entityId = ?2",
                Instant.now().minus(Duration.ofDays(366)), "alt-1"));
        asserter.execute(() -> this.auditRetention.deleteOld());
        asserter.assertThat(() -> this.auditEventRepository.findByEntity(AuditEntity.PAGE, "alt-1"), events -> assertThat(events).isEmpty());
        asserter.assertThat(() -> this.auditEventRepository.findByEntity(AuditEntity.PAGE, "neu-1"), events -> assertThat(events).hasSize(1));
    }
}
