package de.cayu.cms.core.content.control;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageRevision;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.content.entity.RevisionReason;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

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
        page.setSlug("historie");
        page.setTitle("Erste Fassung");
        page.setStatus(PageStatus.DRAFT);
        page.setContent(this.objectMapper.createObjectNode().set("blocks", this.objectMapper.createArrayNode()));

        asserter.execute(() -> this.pageRepository.persist(page));
        asserter.execute(() -> this.pageRevisionRepository.persist(PageRevision.of(page, RevisionReason.SAVED, null)));
        asserter.execute(() -> {
            page.setTitle("Zweite Fassung");
            ((ObjectNode) page.getContent()).put("changed", true);
            return this.pageRevisionRepository.persist(PageRevision.of(page, RevisionReason.PUBLISHED, null));
        });
        asserter.assertThat(() -> this.pageRevisionRepository.findByPage(page.getId()), revisions -> {
            assertThat(revisions).extracting(PageRevision::getTitle).containsExactly("Zweite Fassung", "Erste Fassung");
            assertThat(revisions.get(1).getContent().has("changed")).isFalse();
            assertThat(revisions.get(0).getReason()).isEqualTo(RevisionReason.PUBLISHED);
        });
    }

    @Test
    @RunOnVertxContext
    void sameSlugIsAllowedInAnotherLanguage(final TransactionalUniAsserter asserter) {
        final Page german = this.page("angebot", "de");
        final Page english = this.page("angebot", "en");

        asserter.execute(() -> this.pageRepository.persist(german));
        asserter.execute(() -> this.pageRepository.persist(english));
        asserter.assertThat(() -> this.pageRepository.findBySlug(PageType.PAGE, "en", "angebot"),
                found -> assertThat(found.getId()).isEqualTo(english.getId()));
    }

    private Page page(final String slug, final String language) {
        final Page page = new Page();
        page.setType(PageType.PAGE);
        page.setSlug(slug);
        page.setLanguage(language);
        page.setTitle(slug);
        page.setStatus(PageStatus.DRAFT);
        page.setContent(this.objectMapper.createObjectNode().set("blocks", this.objectMapper.createArrayNode()));
        return page;
    }
}
