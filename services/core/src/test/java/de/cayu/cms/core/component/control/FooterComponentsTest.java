package de.cayu.cms.core.component.control;

import jakarta.inject.Inject;

import org.junit.jupiter.api.Test;
import io.quarkus.test.junit.QuarkusTest;

import static org.assertj.core.api.Assertions.assertThat;

/** The components of the footer (ticket #45) are kept apart: a page finds none of them, the footer none of a page. */
@QuarkusTest
class FooterComponentsTest {

    @Inject
    ComponentRegistry componentRegistry;

    @Test
    void theFooterAndThePagesEachFindOnlyTheirOwn() {
        assertThat(this.componentRegistry.findInFooter("footer-links")).hasValueSatisfying(schema -> assertThat(schema.place()).isEqualTo(ComponentSchema.FOOTER));
        assertThat(this.componentRegistry.find("footer-links")).isEmpty();
        assertThat(this.componentRegistry.findInFooter("text")).isEmpty();
        assertThat(this.componentRegistry.find("text")).hasValueSatisfying(schema -> assertThat(schema.place()).isEqualTo(ComponentSchema.PAGE));
    }
}
