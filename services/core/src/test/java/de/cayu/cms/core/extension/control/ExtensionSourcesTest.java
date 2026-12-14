package de.cayu.cms.core.extension.control;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cayu.cms.core.component.control.FieldKind;
import de.cayu.cms.core.component.control.FieldSchema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** How CaYu reads the programs with blocks it is told about, and which descriptions of blocks it refuses. */
class ExtensionSourcesTest {

    private static final ObjectMapper JSON = JsonMapper.builder().build();

    @Test
    void entriesThatAreNoNameAndAddressAreLeftOut() {
        assertThat(ExtensionBlocks.parse("Shop|http://shop:8095/shop/api/cayu/;\n Laden | https://laden/api/ \n"))
                .containsExactly(new ExtensionBlocks.Source("Shop", "shop", "http://shop:8095/shop/api/cayu/"),
                        new ExtensionBlocks.Source("Laden", "laden", "https://laden/api/"));
        // no address, a name with a path in it, ftp, no "/" at the end, three parts
        assertThat(ExtensionBlocks.parse("Shop;../x|http://a/;Shop|ftp://a/;Shop|http://a;Shop|http://a/|x")).isEmpty();
    }

    @Test
    void typeNamesExtensionAndKey() {
        assertThat(ExtensionBlocks.keyOf("extension:shop:products")).isEqualTo("products");
    }

    @Test
    void descriptionsThatMakeNoSenseAreRefused() {
        final FieldSchema text = this.field(FieldKind.TEXT);
        final Map<String, String> name = Map.of("de", "Produkte");
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("heading", text)))).isNull();
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("Pro dukte", name, Map.of("heading", text)))).contains("key");
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", Map.of(), Map.of("heading", text)))).contains("no name");
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("image", this.field(FieldKind.MEDIA))))).contains("kind");
        // a field shown only "when" a field that does not exist has a value
        final FieldSchema orphan = JSON.convertValue(Map.of("kind", "text", "label", Map.of("de", "Feld"), "when", Map.of("field", "nobody", "is", "x")),
                FieldSchema.class);
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("heading", orphan)))).contains("when");
        // a list may hold only kinds an extension may use either
        final FieldSchema list = JSON.convertValue(Map.of("kind", "list", "fields", Map.of("image", Map.of("kind", "media"))), FieldSchema.class);
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("items", list)))).contains("kind");
        // the editor has no name for a field without a label, nor for a choice without one
        final FieldSchema nameless = JSON.convertValue(Map.of("kind", "text"), FieldSchema.class);
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("heading", nameless)))).contains("label");
        final FieldSchema plain = JSON.convertValue(Map.of("kind", "choice", "label", Map.of("de", "Anzahl"), "choices", List.of(3, 6)), FieldSchema.class);
        assertThat(ExtensionBlocks.problem(new ExtensionBlocks.Described("products", name, Map.of("count", plain)))).contains("label");
    }

    @Test
    void typesBelongToAConfiguredExtensionOnly(@TempDir final Path secrets) throws IOException {
        final ExtensionBlocks blocks = this.blocks(secrets);
        assertThat(blocks.sourceOf("extension:shop:products")).map(ExtensionBlocks.Source::name).contains("Shop");
        assertThat(blocks.sourceOf("extension:laden:products")).isEmpty();
        assertThat(blocks.sourceOf("extension:shop:a:b")).isEmpty();
        assertThat(blocks.sourceOf("text")).isEmpty();

        final ExtensionBlocks.Source shop = blocks.sources().getFirst();
        assertThat(blocks.secretOf(shop)).isNull();
        Files.writeString(secrets.resolve("extension-shop"), "\n");
        assertThat(blocks.secretOf(shop)).isNull();
        Files.writeString(secrets.resolve("extension-shop"), "geheim\n");
        assertThat(blocks.secretOf(shop)).isEqualTo("geheim");
    }

    @Test
    void anAnswerThatIsNoListIsNoAnswer(@TempDir final Path secrets) {
        final ExtensionBlocks blocks = this.blocks(secrets);
        assertThatThrownBy(() -> blocks.described(blocks.sources().getFirst(), "{\"key\": 1}")).isInstanceOf(ExtensionClient.NoAnswer.class);
    }

    private ExtensionBlocks blocks(final Path secrets) {
        final ExtensionBlocks blocks = new ExtensionBlocks();
        blocks.configured = Optional.of("Shop|http://shop:8095/shop/api/cayu/");
        blocks.secrets = secrets.toString();
        blocks.objectMapper = JSON;
        return blocks;
    }

    private FieldSchema field(final FieldKind kind) {
        return JSON.convertValue(Map.of("kind", kind.name().toLowerCase(Locale.ROOT), "label", Map.of("de", "Feld")), FieldSchema.class);
    }
}
