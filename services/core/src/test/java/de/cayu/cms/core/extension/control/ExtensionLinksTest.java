package de.cayu.cms.core.extension.control;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.publish.control.SiteModel.ExtensionLink;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Which links of a program next to CaYu go into the header of the website. */
class ExtensionLinksTest {

    private static final ExtensionBlocks.Source SHOP = new ExtensionBlocks.Source("Shop", "shop", "http://shop:8095/shop/api/cayu/");
    /** Exactly as long as a name in the header may be: still taken. */
    private static final String LONGEST = "x".repeat(ExtensionLinks.NAME_MAX);
    /** One character more than a name in the header may have (ExtensionLinks: 30). */
    private static final String TOO_LONG = "x".repeat(ExtensionLinks.NAME_MAX + 1);

    private final ExtensionLinks links = new ExtensionLinks();

    ExtensionLinksTest() {
        this.links.objectMapper = JsonMapper.builder().build();
    }

    @Test
    void anIconCayuDoesNotHaveIsLeftOutTheLinkStays() {
        assertThat(this.links.valid(SHOP, "[{\"name\": {\"de\": \"Shop\"}, \"href\": \"/shop/\", \"icon\": \"no-such-icon\"}]"))
                .containsExactly(new ExtensionLink(Map.of("de", "Shop"), "/shop/", null));
    }

    @Test
    void onlyNamedLinksOfTheSameWebsiteAndOnlyAFew() {
        assertThat(this.links.valid(SHOP, "[{\"name\": {\"de\": \"" + TOO_LONG + "\"}, \"href\": \"/shop/\"}, {\"name\": {}, \"href\": \"/shop/\"},"
                + " {\"name\": {\"de\": \"A\"}, \"href\": \"https://x/\"}, {\"name\": {\"de\": \"B\"}, \"href\": \"/a b/\"}]")).isEmpty();
        // a tab in the path (JSON \t): the browser drops it and the link leads to //x/
        assertThat(this.links.valid(SHOP, "[{\"name\": {\"de\": \"A\"}, \"href\": \"/\\t/x/\"}]")).isEmpty();
        assertThat(this.links.valid(SHOP, "[{\"name\": {\"de\": \"A\"}, \"href\": \"/a/\"}, {\"name\": {\"de\": \"B\"}, \"href\": \"/b/\"},"
                + " {\"name\": {\"de\": \"C\"}, \"href\": \"/c/\"}]")).hasSize(ExtensionLinks.MAX_PER_EXTENSION);
    }

    @Test
    void aNameExactlyAtTheLimitIsTaken() {
        assertThat(this.links.valid(SHOP, "[{\"name\": {\"de\": \"" + LONGEST + "\"}, \"href\": \"/shop/\"}]"))
                .containsExactly(new ExtensionLink(Map.of("de", LONGEST), "/shop/", null));
    }

    @Test
    void anAnswerThatIsNoListIsNoAnswer() {
        assertThatThrownBy(() -> this.links.valid(SHOP, "{}")).isInstanceOf(ExtensionClient.NoAnswer.class);
    }
}
