package de.cayu.cms.core.content.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.List;
import java.util.Map;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.FieldSchema;
import de.cayu.cms.core.extension.control.ExtensionBlocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The shape of a page's blocks: ids, types, where a block is shown, and blocks of a type CaYu does not know (any more). */
class PageContentRulesTest {

    private static final List<String> VIEWS = List.of("de");
    private static final String INVALID = "page.content.invalid";
    /** A block of an extension that is not running: no schema to check it against, so only its shape counts here. */
    private static final String SLEEPING = ExtensionBlocks.TYPE_PREFIX + "sleeping";
    /** Most blocks of the footer in these tests: two at it get past the count to the check of their type, three are refused. */
    private static final int FOOTER_MAX = 2;

    private final ObjectMapper json = JsonMapper.builder().build();
    private final PageContentValidator validator = new PageContentValidator();

    PageContentRulesTest() {
        // empty: no block type of CaYu is known here, every block below is of an unknown or a sleeping type
        this.validator.componentRegistry = new ComponentRegistry();
        this.validator.componentValidator = new ComponentValidator();
    }

    @Test
    void aBlockOfARunningExtensionIsCheckedAgainstItsFields() {
        // "all" is where every block is shown anyway: not stored; "normal" is
        final FieldSchema text = this.json.convertValue(Map.of("kind", "text", "translatable", true, "label", Map.of("de", "Text")), FieldSchema.class);
        final Map<String, ComponentSchema> running = Map.of(SLEEPING, new ComponentSchema(SLEEPING, false, null, Map.of("t", text), Map.of()));
        final JsonNode checked = this.validatedWith("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"show\": \"all\", \"data\": {\"t\": {\"de\": \"x\"}}},"
                + " {\"type\": \"" + SLEEPING + "\", \"id\": \"b2\", \"show\": \"normal\", \"data\": {\"t\": {\"de\": \"y\"}}}", running);
        assertThat(checked.path(BlockJson.BLOCKS).get(0).has(BlockJson.SHOW)).isFalse();
        assertThat(checked.path(BlockJson.BLOCKS).get(0).has(BlockJson.OPTIONS)).as("no options: none stored").isFalse();
        assertThat(checked.path(BlockJson.BLOCKS).get(0).path(BlockJson.DATA).path("t").path("de").asString()).isEqualTo("x");
        assertThat(checked.path(BlockJson.BLOCKS).get(1).path(BlockJson.SHOW).asString()).isEqualTo(BlockJson.SHOW_NORMAL);
    }

    @Test
    void blockIdsUpToTheLimitAndEachOnce() {
        final String longest = "b".repeat(PageContentValidator.MAX_BLOCK_ID);
        assertThat(this.validated(this.blocks(this.block(longest))).path(BlockJson.BLOCKS).get(0).path(BlockJson.ID).asString()).isEqualTo(longest);
        assertThat(this.refusal(this.blocks(this.block(longest + "b")))).isEqualTo(INVALID);
        assertThat(this.refusal(this.blocks(this.block("b1") + ", " + this.block("b1")))).isEqualTo("page.content.duplicateBlockId");
    }

    @Test
    void typeAndIdAreTextsWithSomethingInThem() {
        assertThat(this.refusal(this.blocks("{\"type\": \" \", \"id\": \"b1\"}"))).isEqualTo(INVALID);
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": 1}"))).isEqualTo(INVALID);
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\"}"))).isEqualTo(INVALID);
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"extra\": 1}"))).isEqualTo(INVALID);
        assertThat(this.refusal(this.blocks("\"b1\""))).isEqualTo(INVALID);
    }

    @Test
    void shownInAllNormalOrEasyLanguageOnly() {
        assertThat(this.validated(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"show\": \"easy\"}"))
                .path(BlockJson.BLOCKS).get(0).path(BlockJson.SHOW).asString()).isEqualTo(BlockJson.SHOW_EASY);
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"show\": \"sometimes\"}"))).isEqualTo(INVALID);
    }

    @Test
    void aBlockOfAnUnknownTypeStaysOnlyAsItWas() throws Exception {
        // e.g. of an earlier theme: kept unchanged, refused once it is changed or new
        final JsonNode previous = this.json.readTree(this.blocks("{\"type\": \"old\", \"id\": \"b1\", \"data\": {\"t\": \"x\"}}"));
        final JsonNode kept = this.validator.validate(previous.deepCopy(), previous, VIEWS);
        assertThat(kept).isEqualTo(previous);
        final JsonNode changed = this.json.readTree(this.blocks("{\"type\": \"old\", \"id\": \"b1\", \"data\": {\"t\": \"y\"}}"));
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> this.validator.validate(changed, previous, VIEWS));
        assertThat(((ErrorDto) refused.getResponse().getEntity()).code()).isEqualTo("block.unknownType");
    }

    @Test
    void aSleepingExtensionBlockIsTakenAsItIsWithValuesOfAnObjectAndNoOptions() {
        final String block = "{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"data\": {\"t\": \"x\"}}";
        assertThat(this.validated(this.blocks(block)).path(BlockJson.BLOCKS).get(0).path(BlockJson.DATA).path("t").asString()).isEqualTo("x");
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"data\": \"x\"}"))).isEqualTo("block.invalidValue");
        assertThat(this.refusal(this.blocks("{\"type\": \"" + SLEEPING + "\", \"id\": \"b1\", \"options\": {}}"))).isEqualTo("block.invalidValue");
    }

    private String block(final String id) {
        return "{\"type\": \"" + SLEEPING + "\", \"id\": \"" + id + "\"}";
    }

    private String blocks(final String blocks) {
        return "{\"blocks\": [" + blocks + "]}";
    }

    private JsonNode validated(final String content) {
        try {
            return this.validator.validate(this.json.readTree(content), null, VIEWS);
        } catch (final Exception exception) {
            throw new IllegalArgumentException(exception);
        }
    }

    private JsonNode validatedWith(final String blocks, final Map<String, ComponentSchema> extensions) {
        try {
            return this.validator.validate(this.json.readTree(this.blocks(blocks)), null, VIEWS, extensions);
        } catch (final Exception exception) {
            throw new IllegalArgumentException(exception);
        }
    }

    @Test
    void theFooterTakesBlocksUpToItsMostAndOnlyOfFooterComponents() {
        // at the most: counted fine, then refused for their type (no component of the footer is known here)
        assertThat(this.footerRefusal("[" + this.block("f1") + ", " + this.block("f2") + "]")).isEqualTo("block.unknownType");
        assertThat(this.footerRefusal("[" + this.block("f1") + ", " + this.block("f2") + ", " + this.block("f3") + "]")).isEqualTo(INVALID);
        assertThat(this.validator.validateFooter(this.json.readTree("[]"), VIEWS, FOOTER_MAX)).isEmpty();
        assertThat(this.footerRefusal("{}")).as("not a list").isEqualTo(INVALID);
        final BadRequestException none = catchThrowableOfType(BadRequestException.class, () -> this.validator.validateFooter(null, VIEWS, FOOTER_MAX));
        assertThat(((ErrorDto) none.getResponse().getEntity()).code()).isEqualTo(INVALID);
    }

    private String footerRefusal(final String blocks) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class,
                () -> this.validator.validateFooter(this.json.readTree(blocks), VIEWS, FOOTER_MAX));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    private String refusal(final String content) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> this.validator.validate(this.json.readTree(content), null, VIEWS));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }
}
