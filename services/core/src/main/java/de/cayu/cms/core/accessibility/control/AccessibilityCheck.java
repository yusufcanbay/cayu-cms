package de.cayu.cms.core.accessibility.control;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.publish.control.EditMarks;
import de.cayu.cms.core.publish.control.ThemeClasses;

/**
 * Checks the content of one page as the website shows it — what an editor can get wrong; the themes and components
 * are accessible by themselves (tested with axe-core). Works on the page rendered with the blocks marked
 * ({@code data-cayu-block}, {@code data-cayu-field}), so every hint names its block and field. Only hints: nothing
 * here stops a page from going online.
 */
public final class AccessibilityCheck {

    /**
     * An image description that is a file name: letters, digits, spaces, ".", "(", ")", "-", then a picture ending,
     * any case. "Wartezimmer 2.JPG" ✓ (reported), "Das Wartezimmer." ✗ (no ending).
     */
    private static final Pattern FILE_NAME = Pattern.compile("^[\\w .()-]+\\.(jpe?g|png|webp|gif|heic|tiff?)$", Pattern.CASE_INSENSITIVE);
    /**
     * An image description that is the name a camera or phone gave the photo: "IMG", "DSC", "PXL", "WhatsApp Image" …,
     * maybe "-", "_" or a space, then a digit and more of the same, any case.
     * "IMG_2034" ✓, "DSC-0012" ✓, "WhatsApp Image 2024-05-01" ✓, "Image of our team" ✗ (no digit after the word).
     */
    private static final Pattern CAMERA_NAME = Pattern.compile("^(img|dsc|dscn|dcim|pxl|photo|image|whatsapp image)[-_ ]?\\d[\\w -]*$",
            Pattern.CASE_INSENSITIVE);
    /** A link text that is only a web address: "http://", "https://" or "www.", then no space. "www.example.de" ✓, "Zur Website" ✗. */
    private static final Pattern ADDRESS = Pattern.compile("^(https?://|www\\.)\\S+$", Pattern.CASE_INSENSITIVE);
    /**
     * Where a sentence ends: the spaces after ".", "!" or "?" (the mark itself stays with the sentence).
     * "Kommen Sie. Wir warten!" → "Kommen Sie." and "Wir warten!".
     */
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?])\\s+");
    /** Between words: spaces and "/" ("Eltern/Kinder" are two words). */
    private static final Pattern WORD_SPLIT = Pattern.compile("[\\s/]+");
    /** Between the parts of a sentence: spaces only — "Mail an info@x.de" → "Mail", "an", "info@x.de"; "Eltern/Kinder" stays one part. */
    private static final Pattern SPACES = Pattern.compile("\\s+");
    /** Between words inside a part that is no address: "/" — "Eltern/Kinder" → "Eltern", "Kinder"; "Eltern" stays as it is. */
    private static final Pattern SLASH = Pattern.compile("/+");
    /** Everything that is not a letter (any language): "AOK," → "AOK", "3x" → "x". */
    private static final Pattern NOT_A_LETTER = Pattern.compile("[^\\p{L}]");
    /** Like NOT_A_LETTER, but "-" and "·" stay — they split long words in Leichte Sprache ("Kranken-Kasse"). */
    private static final Pattern NOT_A_LETTER_OR_SPLIT = Pattern.compile("[^\\p{L}·-]");
    private static final String PARAGRAPH = "p";
    private static final String ALT = "alt";
    /**
     * Where the check reads running text (sentences, words, capitals): paragraphs, list items, headings, quotes,
     * captions, definition lists and the titles of folding boxes. Only for this check — not the tags a text may
     * contain (RichTextSanitizer) or the ones a WordPress import turns into blocks (HtmlToBlocks).
     */
    private static final List<String> TEXT_TAGS = List.of(PARAGRAPH, "li", "h1", "h2", "h3", "h4", "h5", "h6", "blockquote", "figcaption",
            "dt", "dd", "summary");
    private static final String TEXTS = String.join(", ", TEXT_TAGS);
    /** Selects a block, as the renderer marks it in the editor: "[data-cayu-block]". */
    private static final String BLOCK = "[" + EditMarks.BLOCK + "]";
    private static final String TEXTS_IN_BLOCKS = String.join(", ", TEXT_TAGS.stream().map(tag -> BLOCK + " " + tag).toList());
    /** The text of a hero with its photo behind it. */
    private static final String COVER_LEAD = ThemeClasses.selector(ThemeClasses.HERO_COVER) + " " + ThemeClasses.selector(ThemeClasses.HERO_LEAD);
    /** Leichte Sprache: short sentences, short words (long ones split with a hyphen or a middle dot). */
    static final int EASY_SENTENCE_WORDS = 15;
    static final int EASY_WORD_LETTERS = 20;
    /** More words than this in capitals in a row are shouted text; up to it, abbreviations. */
    static final int CAPITAL_WORDS = 3;
    /** A bold paragraph up to this many letters, without a full stop, looks like a heading. */
    static final int BOLD_HEADING_LENGTH = 80;
    /** More letters than this on a photo (hero with background image) are hard to read. */
    static final int HERO_TEXT_LENGTH = 200;
    private static final int SHOWN_LENGTH = 60;

    private final String view;
    /** "hier", "Bild" … in the language of the page (CaYu's words and the website's own, see AccessibilityWords). */
    private final AccessibilityWords.Words words;
    /** Each hint with the place of its element in the page, to give them in the order of the page. */
    private final List<Map.Entry<Integer, AccessibilityHint>> hints = new ArrayList<>();
    private final Set<String> seen = new LinkedHashSet<>();
    private final Map<Element, Integer> places = new IdentityHashMap<>();

    private AccessibilityCheck(final String view, final AccessibilityWords.Words words) {
        this.view = view;
        this.words = words;
    }

    /**
     * The hints for one page in one view, in the order of the page. A hint about a word of the lists carries it as
     * {@code values.word} — the website can choose not to hear about it any more.
     */
    public static List<AccessibilityHint> of(final String html, final String view, final AccessibilityWords.Words words) {
        final AccessibilityCheck check = new AccessibilityCheck(view, words);
        final Document page = Jsoup.parse(html);
        final Element main = page.selectFirst("main");
        if (main == null) {
            return List.of();
        }
        for (final Element element : main.getAllElements()) {
            check.places.put(element, check.places.size());
        }
        check.images(main);
        check.links(main);
        check.headings(main);
        check.videos(main);
        check.texts(main);
        check.buttons(main);
        check.heroText(main);
        return check.hints.stream().sorted(Map.Entry.comparingByKey()).map(Map.Entry::getValue).toList();
    }

    /** An image description that is a file name or just "Bild". */
    private void images(final Element main) {
        for (final Element image : main.select(BLOCK + " img[alt]")) {
            final String alt = image.attr(ALT).strip();
            final String word = WordKind.EMPTY_ALTS.normalize(alt);
            if (alt.isEmpty()) {
                continue;
            }
            if (this.words.emptyAlts().contains(word)) {
                this.add(AccessibilityRule.ALT_MEANINGLESS, image, alt, Map.of(AccessibilityHint.WORD, word));
            } else if (FILE_NAME.matcher(alt).matches() || CAMERA_NAME.matcher(alt).matches()) {
                this.add(AccessibilityRule.ALT_MEANINGLESS, image, alt, Map.of());
            }
        }
    }

    /** Link texts that say nothing, addresses as text, the same text for different targets, documents as PDF. */
    private void links(final Element main) {
        final Map<String, Set<String>> targets = new HashMap<>();
        final Map<String, Element> first = new LinkedHashMap<>();
        for (final Element link : main.select(BLOCK + " a[href]")) {
            final String name = this.nameOf(link);
            final String key = WordKind.VAGUE_LINKS.normalize(name);
            final String href = link.attr("href").strip();
            final String path = withoutQuery(href.toLowerCase(Locale.ROOT));
            if (key.isEmpty()) {
                continue;
            }
            if (this.words.vagueLinks().contains(key)) {
                this.add(AccessibilityRule.LINK_VAGUE, link, name, Map.of(AccessibilityHint.WORD, key));
            } else if (ADDRESS.matcher(name).matches()) {
                this.add(AccessibilityRule.LINK_ADDRESS, link, name, Map.of());
            }
            if (path.endsWith(".pdf")) {
                this.add(AccessibilityRule.LINK_PDF, link, name, Map.of());
            }
            targets.computeIfAbsent(key, _ -> new LinkedHashSet<>()).add(href);
            first.putIfAbsent(key, link);
        }
        // a vague text is told already; the same words for different targets are a problem of their own
        first.forEach((key, link) -> {
            final int count = targets.get(key).size();
            if (count > 1 && !this.words.vagueLinks().contains(key)) {
                final String name = this.nameOf(link);
                this.add(AccessibilityRule.LINK_SAME_TEXT, link, name, Map.of(AccessibilityHint.COUNT, String.valueOf(count)));
            }
        });
    }

    /** The address without "?…" and "#…": "/brief.pdf?v=2" → "/brief.pdf". */
    private static String withoutQuery(final String href) {
        final int question = href.indexOf('?');
        final int hash = href.indexOf('#');
        final int end;
        if (question < 0) {
            end = hash;
        } else if (hash < 0) {
            end = question;
        } else {
            end = Math.min(question, hash);
        }
        return end < 0 ? href : href.substring(0, end);
    }

    /** What a screen reader says for the link: its label, else its text, else the description of its image. */
    private String nameOf(final Element link) {
        final String label = link.attr("aria-label").strip();
        if (!label.isEmpty()) {
            return label;
        }
        final String text = link.text().strip();
        if (!text.isEmpty()) {
            return text;
        }
        final Element image = link.selectFirst("img[alt]");
        return image == null ? "" : image.attr(ALT).strip();
    }

    /** A heading that skips a level (h2 → h4): the outline a screen reader offers has a gap. */
    private void headings(final Element main) {
        int previous = 1;
        for (final Element heading : main.select("h1, h2, h3, h4, h5, h6")) {
            if (heading.text().isBlank()) {
                continue;
            }
            final int level = heading.normalName().charAt(1) - '0';
            if (level > previous + 1) {
                final Map<String, String> levels = Map.of(AccessibilityHint.FROM, String.valueOf(previous), AccessibilityHint.TO, String.valueOf(level));
                this.add(AccessibilityRule.HEADING_JUMP, heading, heading.text(), levels);
            }
            previous = level;
        }
    }

    private void videos(final Element main) {
        for (final Element video : main.select(BLOCK + " video")) {
            if (video.select("track[kind=captions], track[kind=subtitles]").isEmpty()) {
                this.add(AccessibilityRule.VIDEO_WITHOUT_CAPTIONS, video, "", Map.of());
            }
        }
    }

    /** Shouted text, bold paragraphs that are meant as headings, and — in easy language — long sentences and words. */
    private void texts(final Element main) {
        final boolean easy = Languages.isEasy(this.view);
        for (final Element element : main.select(TEXTS_IN_BLOCKS)) {
            // a list item or quote holding paragraphs: those are checked themselves
            final boolean holdsTexts = element.select(TEXTS).stream().anyMatch(inner -> inner != element);
            if (holdsTexts) {
                continue;
            }
            final String text = element.text().strip();
            if (text.isEmpty()) {
                continue;
            }
            if (this.isShouted(text)) {
                this.add(AccessibilityRule.CAPITALS, element, text, Map.of());
            }
            if (this.isBoldHeading(element, text)) {
                this.add(AccessibilityRule.BOLD_PARAGRAPH, element, text, Map.of());
            }
            if (easy) {
                this.easyLanguage(element, text);
            }
        }
    }

    /** More than {@link #CAPITAL_WORDS} words in capitals in a row (abbreviations like "AOK" or "HNO" are fine). */
    private boolean isShouted(final String text) {
        int inRow = 0;
        for (final String word : WORD_SPLIT.split(text)) {
            final String letters = NOT_A_LETTER.matcher(word).replaceAll("");
            if (letters.length() >= 2 && letters.equals(letters.toUpperCase(Locale.ROOT)) && !letters.equals(letters.toLowerCase(Locale.ROOT))) {
                inRow++;
                if (inRow > CAPITAL_WORDS) {
                    return true;
                }
            } else if (!letters.isEmpty()) {
                inRow = 0;
            }
        }
        return false;
    }

    /** A short paragraph of formatted text that is bold as a whole and ends without a full stop. */
    private boolean isBoldHeading(final Element element, final String text) {
        if (!PARAGRAPH.equals(element.normalName()) || element.closest(ThemeClasses.selector(ThemeClasses.TEXT)) == null || text.length() > BOLD_HEADING_LENGTH
                || text.endsWith(".") || element.children().size() != 1) {
            return false;
        }
        final Element only = element.child(0);
        return ("strong".equals(only.normalName()) || "b".equals(only.normalName())) && only.text().strip().equals(text);
    }

    /**
     * An e-mail or web address typed in a text — in any case, also after an opening bracket or quote: "info@praxis.de" ✓,
     * "HTTPS://praxis.de/pfad" ✓, "(www.praxis.de)" ✓, "Www.praxis.de" ✓, "Kranken-Kasse" ✗, "praxis.de" ✗ (looks like a word).
     */
    private static boolean isAddress(final String part) {
        int start = 0;
        while (start < part.length() && !Character.isLetterOrDigit(part.charAt(start))) {
            start++;
        }
        final String word = part.substring(start).toLowerCase(Locale.ROOT);
        return word.contains("@") || word.startsWith("http://") || word.startsWith("https://") || word.startsWith("www.");
    }

    /**
     * The words of a sentence for Leichte Sprache: an address is one word whose length does not count (nobody can split
     * it), everything else is also split at "/" ("Eltern/Kinder" are two words).
     */
    private static List<String> easyWords(final String sentence) {
        final List<String> words = new ArrayList<>();
        for (final String part : SPACES.split(sentence.strip())) {
            if (part.isEmpty()) {
                continue;
            }
            if (isAddress(part)) {
                words.add(part);
                continue;
            }
            for (final String word : SLASH.split(part)) {
                if (!word.isEmpty()) {
                    words.add(word);
                }
            }
        }
        return words;
    }

    private void easyLanguage(final Element element, final String text) {
        for (final String sentence : SENTENCE_END.split(text)) {
            final List<String> words = easyWords(sentence);
            if (words.size() > EASY_SENTENCE_WORDS) {
                final Map<String, String> counts = Map.of(AccessibilityHint.WORDS, String.valueOf(words.size()), AccessibilityHint.MAX, String.valueOf(EASY_SENTENCE_WORDS));
                this.add(AccessibilityRule.EASY_SENTENCE_LONG, element, sentence, counts);
            }
            for (final String word : words) {
                if (isAddress(word)) {
                    // an e-mail or web address cannot be split into shorter words — "sekretariat@example.org" is fine
                    continue;
                }
                final String letters = NOT_A_LETTER_OR_SPLIT.matcher(word).replaceAll("");
                final boolean split = letters.contains("-") || letters.contains("·");
                if (!split && letters.length() > EASY_WORD_LETTERS) {
                    this.add(AccessibilityRule.EASY_WORD_LONG, element, letters, Map.of(AccessibilityHint.MAX, String.valueOf(EASY_WORD_LETTERS)));
                }
            }
        }
    }

    /**
     * A button with a text but nowhere to go — no target, or a page that is not online: the website leaves it out
     * without a word.
     */
    private void buttons(final Element main) {
        for (final Element button : main.select("a" + ThemeClasses.selector(ThemeClasses.BUTTON) + "[href=#]")) {
            final Element label = button.selectFirst(ThemeClasses.selector(ThemeClasses.BUTTON_LABEL));
            final String text = label == null ? "" : label.text().strip();
            if (!text.isEmpty() && !button.hasClass(ThemeClasses.HERO_HIDDEN)) {
                this.add(AccessibilityRule.BUTTON_WITHOUT_TARGET, label, text, Map.of());
            }
        }
    }

    /** Much text on a photo is hard to read — the image behind it shows through, the lines are long. */
    private void heroText(final Element main) {
        for (final Element lead : main.select(COVER_LEAD)) {
            final String text = lead.text().strip();
            if (text.length() > HERO_TEXT_LENGTH && !lead.hasClass(ThemeClasses.HERO_HIDDEN)) {
                this.add(AccessibilityRule.HERO_TEXT_LONG, lead, text, Map.of(AccessibilityHint.MAX, String.valueOf(HERO_TEXT_LENGTH)));
            }
        }
    }

    /** One hint per rule, block and text — the same link twice in one block is told once. */
    private void add(final AccessibilityRule rule, final Element element, final String text, final Map<String, String> values) {
        final Element block = element.closest(BLOCK);
        if (block == null) {
            return;
        }
        final String blockId = block.attr(EditMarks.BLOCK);
        final Element field = element.closest("[" + EditMarks.FIELD + "]");
        final String shown = text.length() > SHOWN_LENGTH ? text.substring(0, SHOWN_LENGTH - 1).strip() + "…" : text;
        if (this.seen.add(rule + "\n" + blockId + "\n" + shown)) {
            final String fieldName = field == null ? null : field.attr(EditMarks.FIELD);
            final AccessibilityHint hint = new AccessibilityHint(rule, blockId, fieldName, shown, values);
            this.hints.add(Map.entry(this.places.getOrDefault(element, 0), hint));
        }
    }
}
