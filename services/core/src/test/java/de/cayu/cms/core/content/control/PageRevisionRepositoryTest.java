package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class PageRevisionRepositoryTest {

    @Inject
    PageRepository pageRepository;

    @Inject
    PageRevisionRepository pageRevisionRepository;

    @Inject
    ObjectMapper objectMapper;

    @Test
    @RunOnVertxContext
    void revisionsAreSnapshotsNewestFirst(final TransactionalUniAsserter asserter) {
        final Page page = new Page();
        page.setType(PageType.PAGE);
        page.setStatus(PageStatus.DRAFT);
        page.getTranslations().put("de", new PageTranslation("historie", "Erste Fassung", null));
        page.setContent(this.objectMapper.createObjectNode().set("blocks", this.objectMapper.createArrayNode()));

        asserter.execute(() -> this.pageRepository.persist(page));
        asserter.execute(() -> this.pageRevisionRepository.persist(PageRevision.of(page, RevisionReason.SAVED, null)));
        asserter.execute(() -> {
            page.getTranslations().get("de").setTitle("Zweite Fassung");
            ((ObjectNode) page.getContent()).put("changed", true);
            return this.pageRevisionRepository.persist(PageRevision.of(page, RevisionReason.PUBLISHED, null));
        });
        asserter.assertThat(() -> this.pageRevisionRepository.findByPage(page.getId()), revisions -> {
            assertThat(revisions).extracting(revision -> revision.getTranslations().at("/de/title").asText())
                    .containsExactly("Zweite Fassung", "Erste Fassung");
            assertThat(revisions.get(1).getContent().has("changed")).isFalse();
            assertThat(revisions.get(0).getReason()).isEqualTo(RevisionReason.PUBLISHED);
        });
    }
}
