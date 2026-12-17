package de.cayu.cms.core.extension.control;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** What CaYu takes from the HTML of a program next to it: the look of the theme, pictures of the same website, nothing that runs or calls out. */
class ExtensionHtmlTest {

    @Test
    void picturesOnlyFromTheSameWebsite() {
        assertThat(ExtensionHtml.clean("<img src=\"/shop/a.webp\" alt=\"A\" width=\"640\" height=\"480\" loading=\"lazy\">"))
                .contains("src=\"/shop/a.webp\"", "width=\"640\"", "loading=\"lazy\"");
        assertThat(ExtensionHtml.clean("<img src=\"//other.example/a.webp\"><img src=\"https://other.example/a.webp\">")).doesNotContain("other.example");
        // a tab (&#9;) in the path: a browser drops a raw one and would load //other.example — never let through as it is
        assertThat(ExtensionHtml.clean("<img src=\"/&#9;/other.example/a.webp\"><img src=\"/a.webp\" srcset=\"/&#9;/other.example/b.webp 2x\">"))
                .doesNotContain("\t", "//other.example");
        assertThat(ExtensionHtml.clean("<picture><source type=\"image/webp\" srcset=\"/a.webp 640w, /b.webp 1280w\" sizes=\"(min-width: 40em) 33vw, 100vw\">"
                + "<img src=\"/a.jpg\" alt=\"\"></picture>")).contains("/a.webp 640w", "/b.webp 1280w", "type=\"image/webp\"", "sizes=");
        assertThat(ExtensionHtml.clean("<img src=\"/a.jpg\" srcset=\"/a.webp 1x, https://other.example/b.webp 2x\" width=\"50%\" loading=\"soon\">"))
                .doesNotContain("srcset", "width", "loading");
    }

    @Test
    void onlyClassesOfCayuAndNothingThatRuns() {
        final String clean = ExtensionHtml.clean("<div class=\"cayu-grid shop-x\" style=\"color:red\" onclick=\"x()\"><script>x()</script>"
                + "<ul role=\"list\"><li><a href=\"/shop/p1\" aria-label=\"Torte\">Torte</a></li></ul><ol role=\"menu\"></ol>"
                + "<span class=\"shop-only\">a</span><iframe src=\"/x\"></iframe><form></form><a href=\"javascript:x()\">b</a></div>");
        assertThat(clean).contains("class=\"cayu-grid\"", "role=\"list\"", "href=\"/shop/p1\"", "aria-label=\"Torte\"")
                .doesNotContain("shop-x", "style", "onclick", "<script", "menu", "shop-only", "<iframe", "<form", "javascript");
    }

    @Test
    void headingsKeepTheirIdsForTheSectionsThatNameThem() {
        assertThat(ExtensionHtml.clean("<section aria-labelledby=\"t1\"><h2 id=\"t1\">Torten</h2><h3 id=\"1x\">x</h3></section>"))
                .contains("aria-labelledby=\"t1\"", "id=\"t1\"").doesNotContain("1x\"");
    }
}
