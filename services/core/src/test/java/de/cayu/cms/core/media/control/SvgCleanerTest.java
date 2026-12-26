package de.cayu.cms.core.media.control;

import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.ws.rs.BadRequestException;

import org.junit.jupiter.api.Test;

import de.cayu.cms.core.common.ErrorDto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Uploaded SVGs: drawings stay, everything that could run, load or exhaust goes — or the file is refused with its reason. */
class SvgCleanerTest {

    private static final String OPEN = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 64 32\">";
    private static final String CLOSE = "</svg>";
    /** The size of OPEN's viewBox. */
    private static final int BOX_WIDTH = 64;
    private static final int BOX_HEIGHT = 32;
    /** width="120px" height="40.4": pixels taken, rounded to whole ones. */
    private static final int SIZED_WIDTH = 120;
    private static final int SIZED_HEIGHT = 40;
    /** width="8" beside an empty viewBox. */
    private static final int FALLBACK_WIDTH = 8;

    @Test
    void drawingWithShapesGradientAndTextStays() {
        final String svg = OPEN + "<defs><linearGradient id=\"g\"><stop offset=\"0\" stop-color=\"#f00\"/></linearGradient></defs>"
                + "<g transform=\"translate(1 1)\"><path d=\"M0 0L10 10\" fill=\"url(#g)\" style=\"stroke:#000;stroke-width:2\"/>"
                + "<text x=\"5\" y=\"20\" font-family=\"Arial\">Praxis &amp; Co</text></g>" + CLOSE;
        final String cleaned = this.cleaned(svg);
        assertThat(cleaned).contains("<linearGradient id=\"g\">").contains("fill=\"url(#g)\"").contains("style=\"stroke:#000;stroke-width:2\"")
                .contains("transform=\"translate(1 1)\"").contains(">Praxis &amp; Co</text>");
    }

    @Test
    void sizeComesFromTheViewBoxElseFromWidthAndHeight() {
        final SvgCleaner.Cleaned box = SvgCleaner.clean(this.bytes(OPEN + CLOSE));
        assertThat(box.width()).isEqualTo(BOX_WIDTH);
        assertThat(box.height()).isEqualTo(BOX_HEIGHT);
        final SvgCleaner.Cleaned sized = SvgCleaner.clean(this.bytes("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"120px\" height=\"40.4\"></svg>"));
        assertThat(sized.width()).isEqualTo(SIZED_WIDTH);
        assertThat(sized.height()).isEqualTo(SIZED_HEIGHT);
        // a viewBox of no size does not count — then width and height
        final SvgCleaner.Cleaned empty = SvgCleaner.clean(this.bytes("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 0 0\" width=\"8\" height=\"4\"></svg>"));
        assertThat(empty.width()).isEqualTo(FALLBACK_WIDTH);
    }

    @Test
    void scriptsEventsForeignObjectsPicturesLinksAndAnimationsGo() {
        final String svg = OPEN + "<script>alert(1)</script><rect width=\"5\" height=\"5\" onload=\"alert(2)\" onclick=\"x()\"/>"
                + "<foreignObject><div xmlns=\"http://www.w3.org/1999/xhtml\">x</div></foreignObject><image href=\"https://evil.example/a.png\"/>"
                + "<a href=\"javascript:alert(3)\"><circle r=\"3\"/></a><animate attributeName=\"href\" to=\"javascript:alert(4)\"/><set to=\"x\"/>"
                + "<iframe src=\"https://evil.example\"/><!-- note --><?php echo 1; ?>" + CLOSE;
        final String cleaned = this.cleaned(svg);
        assertThat(cleaned).contains("<rect height=\"5\" width=\"5\"/>")
                .doesNotContain("script").doesNotContain("alert").doesNotContain("onload").doesNotContain("onclick").doesNotContain("foreignObject")
                .doesNotContain("image").doesNotContain("evil").doesNotContain("<a").doesNotContain("circle").doesNotContain("animate")
                .doesNotContain("<set").doesNotContain("iframe").doesNotContain("note").doesNotContain("php");
    }

    @Test
    void referencesOnlyInsideTheFile() {
        final String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" viewBox=\"0 0 9 9\">"
                + "<use href=\"#a\"/><use xlink:href=\"#b\"/><use href=\"https://evil.example/s.svg#a\"/><use xlink:href=\"data:image/svg+xml,x\"/>"
                + "<rect fill=\"url(https://evil.example/p)\" stroke=\"url( '#c' )\"/>" + CLOSE;
        final String cleaned = this.cleaned(svg);
        assertThat(cleaned).contains("<use href=\"#a\"/>").contains("xlink:href=\"#b\"").contains("stroke=\"url( '#c' )\"")
                .doesNotContain("evil").doesNotContain("data:");
    }

    @Test
    void stylesThatLoadOrHideSomethingGo() {
        final String svg = OPEN + "<style>.a{fill:red}</style><style>@import url(https://evil.example/x.css);</style>"
                + "<style>.b{fill:url(https://evil.example/p)}</style><style>.c{background:\\75rl(x)}</style>"
                + "<rect class=\"a\" style=\"fill:red;position:fixed\"/><rect style=\"fill:url(#ok);\"/><circle style=\"fill:url(https://evil.example)\"/>" + CLOSE;
        final String cleaned = this.cleaned(svg);
        assertThat(cleaned).contains("<style>.a{fill:red}</style>").contains("style=\"fill:url(#ok);\"")
                .doesNotContain("evil").doesNotContain("import").doesNotContain("\\75").doesNotContain("position");
    }

    @Test
    void otherNamespacesAndTheirDeclarationsGo() {
        final String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:inkscape=\"http://www.inkscape.org/namespaces/inkscape\" viewBox=\"0 0 9 9\">"
                + "<inkscape:grid/><rect inkscape:label=\"x\" width=\"1\" height=\"1\"/>" + CLOSE;
        assertThat(this.cleaned(svg)).doesNotContain("inkscape").contains("<rect height=\"1\" width=\"1\"/>");
    }

    @Test
    void refusedFilesSayWhy() {
        assertThat(this.refused("<?xml version=\"1.0\"?><!DOCTYPE svg [<!ENTITY a \"aaaa\">]><svg xmlns=\"http://www.w3.org/2000/svg\">&a;</svg>"))
                .isEqualTo(SvgCleaner.DOCTYPE);
        assertThat(this.refused("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 9 9\"><rect>")).isEqualTo(SvgCleaner.UNREADABLE);
        assertThat(this.refused("<html xmlns=\"http://www.w3.org/1999/xhtml\"></html>")).isEqualTo(SvgCleaner.NOT_SVG);
        // svg without its namespace is not drawn as SVG by browsers
        assertThat(this.refused("<svg viewBox=\"0 0 9 9\"></svg>")).isEqualTo(SvgCleaner.NOT_SVG);
        assertThat(this.refused("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"50%\" height=\"20\"></svg>")).isEqualTo(SvgCleaner.NO_SIZE);
        assertThat(this.refused("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>")).isEqualTo(SvgCleaner.NO_SIZE);
    }

    /** A viewBox that is none does not count — like one of no size: then width and height, else the file is refused (never an error of the server). */
    @Test
    void aViewBoxWithBrokenNumbersDoesNotCount() {
        for (final String broken : List.of("0 0 1.2.3 4", "0 0 . 4", "0.0.0 0 9 9")) {
            final String start = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"" + broken + "\"";
            assertThat(this.refused(start + ">" + CLOSE)).isEqualTo(SvgCleaner.NO_SIZE);
            assertThat(SvgCleaner.clean(this.bytes(start + " width=\"8\" height=\"4\">" + CLOSE)).width()).isEqualTo(FALLBACK_WIDTH);
        }
    }

    @Test
    void sidesUpToTheLimitAreTakenLargerOnesRefused() {
        assertThat(SvgCleaner.clean(this.bytes(this.wide(String.valueOf(SvgCleaner.MAX_SIDE)))).width()).isEqualTo(SvgCleaner.MAX_SIDE);
        assertThat(this.refused(this.wide(String.valueOf(SvgCleaner.MAX_SIDE + 1)))).isEqualTo(SvgCleaner.NO_SIZE);
        // more digits than a whole number of the database holds: became 1 pixel before
        assertThat(this.refused(this.wide("99999999999999999999"))).isEqualTo(SvgCleaner.NO_SIZE);
    }

    private String wide(final String width) {
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + width + " 4\">" + CLOSE;
    }

    @Test
    void nestingUpToTheLimitIsTakenOneDeeperRefused() {
        // the root counts as the first level
        assertThat(this.cleaned(this.nested(SvgCleaner.MAX_DEPTH - 1))).contains("<g>");
        assertThat(this.refused(this.nested(SvgCleaner.MAX_DEPTH))).isEqualTo(SvgCleaner.TOO_DEEP);
    }

    @Test
    void sizeUpToTheLimitIsTakenOneByteMoreRefused() {
        final String start = OPEN + "<desc>";
        final String end = "</desc>" + CLOSE;
        final String exact = start + "x".repeat(SvgCleaner.MAX_BYTES - start.length() - end.length()) + end;
        assertThat(this.bytes(exact)).hasSize(SvgCleaner.MAX_BYTES);
        assertThat(SvgCleaner.clean(this.bytes(exact)).width()).isEqualTo(BOX_WIDTH);
        final String over = start + "x".repeat(SvgCleaner.MAX_BYTES - start.length() - end.length() + 1) + end;
        assertThat(this.refused(over)).isEqualTo(SvgCleaner.TOO_LARGE);
    }

    /** An SVG with {@code groups} groups one inside the other below the root. */
    private String nested(final int groups) {
        return OPEN + "<g>".repeat(groups) + "</g>".repeat(groups) + CLOSE;
    }

    private String cleaned(final String svg) {
        return new String(SvgCleaner.clean(this.bytes(svg)).svg(), StandardCharsets.UTF_8);
    }

    private String refused(final String svg) {
        final BadRequestException refused = catchThrowableOfType(BadRequestException.class, () -> SvgCleaner.clean(this.bytes(svg)));
        return ((ErrorDto) refused.getResponse().getEntity()).code();
    }

    private byte[] bytes(final String svg) {
        return svg.getBytes(StandardCharsets.UTF_8);
    }
}
