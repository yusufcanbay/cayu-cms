package de.cayu.cms.core.content.control;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;

import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class PageRepositoryTest {

    @Inject
    PageRepository pageRepository;

    @Inject
    ObjectMapper objectMapper;

    @Test
    @RunOnVertxContext
    void persistAndFindBySlugPerLanguage(final TransactionalUniAsserter asserter) throws Exception {
        final Page page = new Page();
        page.setType(PageType.PAGE);
        page.setStatus(PageStatus.DRAFT);
        page.getTranslations().put("de", new PageTranslation("repo-kontakt", "Kontakt", null));
        page.getTranslations().put("en", new PageTranslation("repo-contact", "Contact", null));
        page.setContent(this.objectMapper.readTree("""
                {"blocks": [{"type": "text", "id": "b1", "data": {"text": {"de": "Hallo", "en": "Hello"}}}]}"""));

        asserter.execute(() -> this.pageRepository.persist(page));
        asserter.assertThat(() -> this.pageRepository.findBySlug(PageType.PAGE, "en", "repo-contact"), found -> {
            assertThat(found.getId()).isEqualTo(page.getId());
            assertThat(found.getDateCreated()).isNotNull();
            assertThat(found.getTranslations()).containsOnlyKeys("de", "en");
            assertThat(found.getContent().at("/blocks/0/data/text/en").asText()).isEqualTo("Hello");
        });
        asserter.assertThat(() -> this.pageRepository.findBySlug(PageType.PAGE, "de", "repo-contact"),
                found -> assertThat(found).isNull());
    }
}
