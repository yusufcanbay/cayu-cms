package de.cayu.cms.core.content.control;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageType;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

@QuarkusTest
class PageRepositoryTest {

    @Inject
    PageRepository pageRepository;

    @Inject
    ObjectMapper objectMapper;

    @Test
    @RunOnVertxContext
    void persistAndFindBySlug(final TransactionalUniAsserter asserter) throws Exception {
        final Page page = new Page();
        page.setType(PageType.PAGE);
        page.setSlug("kontakt");
        page.setTitle("Kontakt");
        page.setStatus(PageStatus.DRAFT);
        page.setContent(this.objectMapper.readTree("{\"blocks\":[{\"type\":\"text\",\"id\":\"b1\",\"data\":{\"html\":\"Hallo\"}}]}"));

        asserter.execute(() -> this.pageRepository.persist(page));
        asserter.assertThat(() -> this.pageRepository.findBySlug(PageType.PAGE, "de", "kontakt"), found -> {
            assertThat(found.getId()).isNotNull();
            assertThat(found.getDateCreated()).isNotNull();
            assertThat(found.getContent().get("blocks").get(0).get("type").asText()).isEqualTo("text");
            assertThat(found.getPublishedContent()).isNull();
        });
    }
}
