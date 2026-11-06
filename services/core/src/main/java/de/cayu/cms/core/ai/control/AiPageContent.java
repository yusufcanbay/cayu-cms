package de.cayu.cms.core.ai.control;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import de.cayu.cms.core.common.TextRules;
import de.cayu.cms.core.publish.control.EditMarks;
import de.cayu.cms.core.publish.control.ThemeClasses;

/**
 * What the AI gets of a page: its text block by block (headings, paragraphs, links with their target, images with their
 * description) — from the page as rendered for the check, with the blocks marked. Never forms' answers: a page holds
 * none. Long pages are cut at {@link #MAX_LETTERS}; at most {@link #MAX_IMAGES} images are named for sending.
 */
public final class AiPageContent {

    static final int MAX_LETTERS = 24_000;
    static final int MAX_IMAGES = 6;
    private static final Set<String> TEXTS = Set.of("p", "li", "blockquote", "figcaption", "dt", "dd", "summary", "td", "th",
            "caption", "label", "legend");
    private static final String HREF = "href";
    /** Selects a block, as the renderer marks it in the editor: "[data-cayu-block]". */
    private static final String IN_BLOCK = "[" + EditMarks.BLOCK + "]";
    /** A part of a hero the editor hid — not shown, so not sent to the AI. */
    private static final String HIDDEN = ThemeClasses.selector(ThemeClasses.HERO_HIDDEN);
    /** The id of a medium in an image address (group 1): "/media/0190f5c4-…-000000000001/foto-480.webp" → the id. */
    private static final Pattern MEDIA = Pattern.compile("/media/([0-9a-f-]{36})/");

    /** An image of the page: the medium and its description ("" = marked as decorative). */
    public record Image(UUID mediaId, String alt) {
    }

    private final StringBuilder text = new StringBuilder();
    private final List<Image> images = new ArrayList<>();
    private final List<String> blockIds = new ArrayList<>();

    private AiPageContent() {
    }

    /** The page as text for the AI, its images and the ids of its blocks (an answer may only name those). */
    public static AiPageContent of(final String html) {
        final AiPageContent content = new AiPageContent();
        final Document page = Jsoup.parse(html);
        final Element main = page.selectFirst("main");
        if (main == null) {
            return content;
        }
        final Element title = main.selectFirst("h1");
        if (title != null && title.closest(IN_BLOCK) == null) {
            content.line("# " + title.text());
        }
        for (final Element block : main.select(IN_BLOCK)) {
            if (block.parent() != null && block.parent().closest(IN_BLOCK) != null) {
                continue;
            }
            content.block(block);
        }
        return content;
    }

    public String text() {
        return this.text.length() > MAX_LETTERS ? this.text.substring(0, MAX_LETTERS) + "\n[…]" : this.text.toString();
    }

    public List<Image> images() {
        return this.images;
    }

    public List<String> blockIds() {
        return this.blockIds;
    }

    private void block(final Element block) {
        final String id = block.attr(EditMarks.BLOCK);
        this.blockIds.add(id);
        this.line("");
        this.line("[block " + id + "]");
        for (final Element element : block.getAllElements()) {
            if (element.closest(HIDDEN) != null) {
                continue;
            }
            final String name = element.normalName();
            if (TextRules.isHeadingTag(name)) {
                this.line("#".repeat(name.charAt(1) - '0') + " " + element.text());
            } else if (TEXTS.contains(name) && !this.holdsTexts(element) && !element.text().isBlank()) {
                this.line(this.marker(element) + element.text());
            } else if ("a".equals(name) && element.hasAttr(HREF)) {
                this.line("[link: \"" + element.text() + "\" -> " + element.attr(HREF) + "]");
            } else if ("img".equals(name)) {
                this.image(element);
            }
        }
    }

    private void image(final Element image) {
        final Matcher media = MEDIA.matcher(image.attr("src"));
        final String alt = image.attr("alt").strip();
        final int number = this.images.size() + 1;
        this.line("[image " + number + ": description \"" + alt + "\"" + (alt.isEmpty() ? " (marked as decorative)" : "") + "]");
        if (media.find()) {
            // the id of the medium in the address of the image
            final int mediaId = 1;
            final UUID id = UUID.fromString(media.group(mediaId));
            this.images.add(new Image(id, alt));
        }
    }

    /**
     * What a reader sees but plain text does not say: a question of an expandable list ({@code summary} — a control
     * screen readers announce) and the items of a list.
     */
    private String marker(final Element element) {
        if ("summary".equals(element.normalName())) {
            return "[question] ";
        }
        if (element.closest("li") != null) {
            return "- ";
        }
        return "";
    }

    private boolean holdsTexts(final Element element) {
        for (final Element inner : element.getAllElements()) {
            if (inner != element && (TEXTS.contains(inner.normalName()) || TextRules.isHeadingTag(inner.normalName()))) {
                return true;
            }
        }
        return false;
    }

    private void line(final String line) {
        this.text.append(line).append('\n');
    }
}
