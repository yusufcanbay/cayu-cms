package de.cayu.cms.core.component.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fields of the contact box are named in three more places by hand: the schema of the block, what one types before applying a template
 * (SiteBasicsDto) and the footer of the theme. Here they must all say the same as ContactField.
 */
class ContactFieldTest {

    private static final Path SCHEMA = Path.of("src/main/resources/components/" + ContactField.BLOCK + ".json");
    private static final Path LAYOUT = Path.of("../themes/klar/layout.html");

    @Test
    void theBlockHasEveryField() throws IOException {
        final JsonNode schema = new ObjectMapper().readTree(SCHEMA.toFile());
        assertThat(schema.path("type").asText()).isEqualTo(ContactField.BLOCK);
        for (final ContactField field : ContactField.values()) {
            assertThat(schema.path("fields").has(field.key())).as("contact-box.json has %s", field.key()).isTrue();
        }
    }

    @Test
    void theBasicsAreTheFieldsInTheirOrder() {
        final List<String> components = Arrays.stream(SiteBasicsDto.class.getRecordComponents()).map(RecordComponent::getName).toList();
        assertThat(components).containsExactlyElementsOf(Arrays.stream(ContactField.values()).map(ContactField::key).toList());
        final SiteBasicsDto basics = new SiteBasicsDto("Praxis", "Weg 1", "12345", "Ort", "+49 1", "a@b.de");
        assertThat(basics.value(ContactField.POSTAL_CODE)).isEqualTo("12345");
        assertThat(basics.value(ContactField.EMAIL)).isEqualTo("a@b.de");
    }

    @Test
    void theFooterShowsAddressPhoneAndMail() throws IOException {
        final String layout = Files.readString(LAYOUT);
        // the name in the footer is the website's own, not the one of the box
        Arrays.stream(ContactField.values()).filter(field -> field != ContactField.NAME)
                .forEach(field -> assertThat(layout).as("layout.html shows %s", field.key()).contains("footerContact." + field.key()));
    }
}
