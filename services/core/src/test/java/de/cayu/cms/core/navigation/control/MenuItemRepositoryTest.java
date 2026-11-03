package de.cayu.cms.core.navigation.control;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.hibernate.reactive.panache.TransactionalUniAsserter;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;

import de.cayu.cms.core.content.control.PageRepository;
import de.cayu.cms.core.content.entity.Page;
import de.cayu.cms.core.content.entity.PageStatus;
import de.cayu.cms.core.content.entity.PageTranslation;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.navigation.entity.Menu;
import de.cayu.cms.core.navigation.entity.MenuItem;

import static org.assertj.core.api.Assertions.assertThat;

@QuarkusTest
class MenuItemRepositoryTest {

    @Inject
    MenuItemRepository menuItemRepository;

    @Inject
    PageRepository pageRepository;

    @Inject
    ObjectMapper objectMapper;

    @Test
    @RunOnVertxContext
    void findByMenuSortsByPositionAndLoadsPage(final TransactionalUniAsserter asserter) {
        final Page page = new Page();
        page.setType(PageType.PAGE);
        page.getTranslations().put("de", new PageTranslation("ueber-uns", "Über uns", null));
        page.setStatus(PageStatus.DRAFT);
        page.setContent(this.objectMapper.createObjectNode().set("blocks", this.objectMapper.createArrayNode()));

        final MenuItem external = this.menuItem("Shop", 2);
        external.setUrl("https://example.org");
        final MenuItem internal = this.menuItem("Über uns", 1);
        internal.setPage(page);

        asserter.execute(() -> this.pageRepository.persist(page));
        asserter.execute(() -> this.menuItemRepository.persist(external));
        asserter.execute(() -> this.menuItemRepository.persist(internal));
        asserter.assertThat(() -> this.menuItemRepository.findByMenu(Menu.MAIN), items -> {
            assertThat(items).extracting(item -> item.getLabels().get("de").asText()).containsExactly("Über uns", "Shop");
            assertThat(items.get(0).getPage().getId()).isEqualTo(page.getId());
        });
    }

    private MenuItem menuItem(final String label, final int position) {
        final MenuItem item = new MenuItem();
        item.setMenu(Menu.MAIN);
        item.setLabels(this.objectMapper.createObjectNode().put("de", label));
        item.setPosition(position);
        return item;
    }
}
