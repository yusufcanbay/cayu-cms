package de.cayu.cms.core.social.control;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.List;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;
import de.cayu.cms.core.component.control.SiteIcons;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** The platforms of contracts/social.json and the links as they are stored: which platform an address tells, what is refused, what a screen reader hears. */
class SocialPlatformsTest {

    private static final String INSTAGRAM = "https://www.instagram.com/praxis";

    @Test
    void anAddressTellsItsPlatformByItsHost() {
        assertThat(SocialPlatforms.of(INSTAGRAM)).isEqualTo("instagram");
        assertThat(SocialPlatforms.of("https://de.linkedin.com/company/praxis")).isEqualTo("linkedin");
        assertThat(SocialPlatforms.of(" https://twitter.com/praxis ")).isEqualTo("x");
        // only the host itself or one below it — not one that ends with the same letters
        assertThat(SocialPlatforms.of("https://notinstagram.com/praxis")).isEqualTo(SocialPlatforms.OTHER);
    }

    @Test
    void anUnknownHostWithAtIsMastodonOtherwiseOther() {
        assertThat(SocialPlatforms.of("https://social.example/@praxis")).isEqualTo(SocialPlatforms.MASTODON);
        assertThat(SocialPlatforms.of("https://example.org/praxis")).isEqualTo(SocialPlatforms.OTHER);
        assertThat(SocialPlatforms.of("instagram.com/praxis")).isEqualTo(SocialPlatforms.OTHER);
        assertThat(SocialPlatforms.of("https://example.org/a b")).isEqualTo(SocialPlatforms.OTHER);
        assertThat(SocialPlatforms.of(null)).isEqualTo(SocialPlatforms.OTHER);
    }

    @Test
    void aScreenReaderHearsThePlatformOrForOtherTheHost() {
        assertThat(SocialPlatforms.name("youtube", "https://youtube.com/@praxis")).isEqualTo("YouTube");
        assertThat(SocialPlatforms.name(SocialPlatforms.OTHER, "https://www.example.org/praxis")).isEqualTo("example.org");
        assertThat(SocialPlatforms.name(SocialPlatforms.OTHER, "mailto:a")).isEqualTo("mailto:a");
    }

    @Test
    void everyPlatformHasItsIconOtherTheLinkIcon() {
        for (final String key : SocialPlatforms.keys()) {
            assertThat(SiteIcons.socialSvg(key)).as(key).startsWith("<svg ").contains("aria-hidden=\"true\"");
        }
        assertThat(SocialPlatforms.keys()).last().isEqualTo(SocialPlatforms.OTHER);
        assertThat(SiteIcons.socialSvg("myspace")).isEmpty();
    }

    @Test
    void onlyWebAddressesOfKnownPlatformsAreSaved() {
        assertThat(SocialLinks.checked(List.of(new SocialLinkDto("instagram", " " + INSTAGRAM + " "))))
                .containsExactly(new SocialLinkDto("instagram", INSTAGRAM));
        assertThat(refusal(List.of(new SocialLinkDto("myspace", INSTAGRAM)))).isEqualTo("social.unknownPlatform");
        for (final String bad : List.of("javascript:alert(1)", "/kontakt", "mailto:praxis@example.org", "https://", "https://a b")) {
            assertThat(refusal(List.of(new SocialLinkDto(SocialPlatforms.OTHER, bad)))).as(bad).isEqualTo("social.badUrl");
        }
    }

    @Test
    void anAddressMayBeAsLongAsTheLimitNotLonger() {
        final String start = "https://example.org/";
        final String longest = start + "a".repeat(SocialLinks.MAX_URL - start.length());
        assertThat(SocialLinks.isWebAddress(longest)).isTrue();
        assertThat(SocialLinks.isWebAddress(longest + "a")).isFalse();
    }

    @Test
    void atMostTheLimitOfLinks() {
        final SocialLinkDto link = new SocialLinkDto("instagram", INSTAGRAM);
        assertThat(SocialLinks.checked(Collections.nCopies(SocialLinks.MAX_LINKS, link))).hasSize(SocialLinks.MAX_LINKS);
        assertThat(refusal(Collections.nCopies(SocialLinks.MAX_LINKS + 1, link))).isEqualTo("social.tooMany");
    }

    @Test
    void aStoredValueLosesWhatIsNoLinkAndKeepsTheRestInOrder() {
        final List<SocialLinkDto> links = List.of(new SocialLinkDto("x", "https://x.com/a"), new SocialLinkDto("instagram", INSTAGRAM));
        assertThat(SocialLinks.listOf(SocialLinks.stored(links))).isEqualTo(links);
        final ObjectNode stored = SocialLinks.stored(links);
        ((ArrayNode) stored.get(SocialLinks.LIST)).addObject().put(SocialLinks.PLATFORM, "x").put(SocialLinks.URL, "javascript:x");
        assertThat(SocialLinks.listOf(stored)).isEqualTo(links);
        assertThat(SocialLinks.listOf(null)).isEmpty();
        assertThat(SocialLinks.read(SocialLinks.written(Collections.nCopies(SocialLinks.MAX_LINKS + 1, links.getFirst())))).hasSize(SocialLinks.MAX_LINKS);
    }

    private static String refusal(final List<SocialLinkDto> links) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> SocialLinks.checked(links));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }
}
