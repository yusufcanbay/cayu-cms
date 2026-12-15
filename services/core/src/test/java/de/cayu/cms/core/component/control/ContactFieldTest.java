package de.cayu.cms.core.component.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.address.boundary.AddressDto;
import de.cayu.cms.core.sitetemplate.boundary.SiteBasicsDto;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The fields of an address are named in four more places by hand: the address the admin sends (AddressDto), what one types before applying a
 * template (SiteBasicsDto), the contact box and the footer of the theme. Here they must all say the same as ContactField.
 */
class ContactFieldTest {

    private static final Path SCHEMA = Path.of("src/main/resources/components/" + ContactField.BLOCK + ".json");
    private static final Path FOOTER = Path.of("../themes/basis/footer/footer-contact.html");
    private static final Path BLOCK = Path.of("../themes/basis/blocks/" + ContactField.BLOCK + ".html");

    @Test
    void theBlockShowsEveryFieldOfItsAddress() throws IOException {
        final JsonNode schema = JsonMapper.builder().build().readTree(SCHEMA.toFile());
        assertThat(schema.path("type").asString()).isEqualTo(ContactField.BLOCK);
        assertThat(schema.path("fields").path(ContactField.ADDRESS).path("kind").asString()).isEqualTo(FieldKind.ADDRESS.json());
        final String template = Files.readString(BLOCK);
        for (final ContactField field : ContactField.values()) {
            assertThat(template).as("contact-box.html shows %s", field.key()).contains("address." + field.key());
        }
    }

    @Test
    void theAddressIsTheFieldsInTheirOrder() {
        final List<String> components = Arrays.stream(AddressDto.class.getRecordComponents()).map(RecordComponent::getName).toList();
        assertThat(components.subList(1, ContactField.values().length + 1)).containsExactlyElementsOf(ContactField.keys());
        final List<String> values = List.of("Praxis", "Weg 1", "12345", "Ort", "+49 1", "a@b.de");
        final AddressDto address = new AddressDto(null, values.get(0), values.get(1), values.get(2), values.get(3), values.get(4), values.get(5), true, List.of());
        for (final ContactField field : ContactField.values()) {
            assertThat(address.value(field)).isEqualTo(values.get(field.ordinal()));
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
        final String layout = Files.readString(FOOTER);
        // the name in the footer is the website's own, not the one of the box
        Arrays.stream(ContactField.values()).filter(field -> field != ContactField.NAME)
                .forEach(field -> assertThat(layout).as("footer-contact.html shows %s", field.key()).contains("footerContact." + field.key()));
    }
}
