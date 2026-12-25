package de.cayu.cms.core.component.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.TextRules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Fields for an e-mail address and a phone number (blocks of extensions have them): a valid one taken, up to its length, one character more
 * refused even where the pattern alone would let it through; and what counts as no value at all.
 */
class ContactKindsTest {

    private static final List<String> VIEWS = List.of("de");
    private static final ObjectMapper JSON = JsonMapper.builder().build();
    /** The longest part before the "@" the pattern takes (TextRules.EMAIL). */
    private static final int LOCAL_PART = 64;
    private static final String DOMAIN_END = ".de";

    private final ComponentValidator validator = new ComponentValidator();

    @Test
    void anEMailAddressUpToItsLength() {
        // 64 + "@" + domain + ".de": the domain fits the pattern on both sides, only the whole length decides
        final String local = "a".repeat(LOCAL_PART);
        final int domain = TextRules.EMAIL_LENGTH - LOCAL_PART - 1 - DOMAIN_END.length();
        final String longest = local + "@" + "b".repeat(domain) + DOMAIN_END;
        assertThat(this.checked("email", longest)).isEqualTo(longest);
        assertThatThrownBy(() -> this.checked("email", local + "@" + "b".repeat(domain + 1) + DOMAIN_END)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> this.checked("email", "praxis@localhost")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aPhoneNumberUpToItsLength() {
        // "+" and digits: the pattern would take one more, the length does not
        final String longest = "+" + "1".repeat(ComponentValidator.PHONE_LENGTH - 1);
        assertThat(this.checked("phone", longest)).isEqualTo(longest);
        assertThatThrownBy(() -> this.checked("phone", longest + "1")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> this.checked("phone", "030 abc")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aNumberIsNoAddress() {
        final ObjectNode data = JsonNodeFactory.instance.objectNode().put("value", 5);
        assertThatThrownBy(() -> this.validator.validateData("b1", this.schema("email", false), data, VIEWS)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void emptyValuesAreLeftOut() {
        // nothing, nothing in a language, only spaces in formatted text: the block has no such value
        final ObjectNode data = JsonNodeFactory.instance.objectNode();
        data.putNull("value");
        assertThat(this.validator.validateData("b1", this.schema("text", true), data, VIEWS).has("value")).isFalse();
        data.putObject("value").putNull("de");
        assertThat(this.validator.validateData("b1", this.schema("text", true), data, VIEWS).has("value")).isFalse();
        data.putObject("value").put("de", "   ");
        assertThat(this.validator.validateData("b1", this.schema("richtext", true), data, VIEWS).has("value")).isFalse();
    }

    private ComponentSchema schema(final String kind, final boolean translatable) {
        final FieldSchema field = JSON.convertValue(Map.of("kind", kind, "translatable", translatable, "label", Map.of("de", "Feld")), FieldSchema.class);
        return new ComponentSchema("extension:test:contact", false, null, Map.of("value", field), Map.of());
    }

    private String checked(final String kind, final String value) {
        final ComponentSchema schema = this.schema(kind, false);
        final ObjectNode data = JsonNodeFactory.instance.objectNode().put("value", value);
        return this.validator.validateData("b1", schema, data, VIEWS).path("value").asString();
    }
}
