package de.cayu.cms.core.publish.control;

import java.time.YearMonth;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.content.entity.PageType;

/**
 * URL rules of the public site. The default language lives at the root, other languages below
 * {@code /<language>/}; the easy-language variant below {@code <language prefix>/<easy segment>/}
 * (e.g. {@code /leichte-sprache/}); posts below {@code .../blog/}.
 */
public final class SitePaths {

    private static final String BLOG = "blog";
    /** The file of the feed in the blog folder. */
    private static final String FEED = "feed.xml";
    private static final String SEARCH = "search";
    private static final String FORM = "form";
    private static final String REGISTRATION = "registration";
    private static final String ARCHIVE = "archive";
    private static final String MONTH = "month";
    private static final String ICAL = "ical";
    /** The contact cards of contact boxes with a QR code: {@code /vcard/<address id>.vcf} and {@code .svg} (ContactCards). */
    public static final String CONTACT_CARDS = "vcard";
    /**
     * Sections of the website that are no pages: posts, search, the pages after sending a form, registration for dates, past dates, months of dates,
     * calendars to subscribe to, contact cards.
     */
    public static final Set<String> SECTIONS = Set.of(BLOG, SEARCH, FORM, REGISTRATION, ARCHIVE, MONTH, ICAL, CONTACT_CARDS);
    /** Addresses Caddy serves outside the website (docker/Caddyfile): stylesheets and fonts, media, admin, API, passkey login. */
    public static final Set<String> SERVER_PATHS = Set.of("assets", "media", "admin", "api", "q");
    /** First segments a page must not take: it would hide a section or never be reached. */
    public static final Set<String> RESERVED = Stream.concat(SECTIONS.stream(), SERVER_PATHS.stream()).collect(Collectors.toUnmodifiableSet());

    /**
     * Everything a page must not be called: {@link #RESERVED}, and where a language lives — its code ({@code /en/}) and the address of its
     * easy-language variant ({@code /leichte-sprache/}, {@code /en/easy-read/}). For every language CaYu has, not only those switched on: switching
     * one on later must not hide a page. Read when needed (the texts come from the running application).
     */
    public static Set<String> reservedForPages() {
        final Set<String> reserved = new HashSet<>(RESERVED);
        for (final String language : Languages.SUPPORTED) {
            reserved.add(language);
            reserved.add(SiteTexts.messages(language).easyLanguagePath());
        }
        return reserved;
    }

    private final String defaultLanguage;
    private final UnaryOperator<String> easySegment;

    /** The addresses of a website with this main language; the easy-language segment of each language from its website texts. */
    public static SitePaths of(final String defaultLanguage) {
        return new SitePaths(defaultLanguage, language -> SiteTexts.messages(language).easyLanguagePath());
    }

    /**
     * @param easySegment language → URL segment of its easy-language variant, e.g. {@code de → leichte-sprache}
     */
    private SitePaths(final String defaultLanguage, final UnaryOperator<String> easySegment) {
        this.defaultLanguage = defaultLanguage;
        this.easySegment = easySegment;
    }

    public String home(final String view) {
        return this.prefix(view) + "/";
    }

    /** {@code slug} is the slug of the base language (the easy variant has none of its own). */
    public String of(final PageType type, final String slug, final String view) {
        final String section = switch (type) {
            case POST -> "/" + BLOG;
            case PAGE -> "";
        };
        return this.prefix(view) + section + "/" + slug + "/";
    }

    /** List of all posts of a view: {@code …/blog/}. */
    public String blog(final String view) {
        return this.prefix(view) + "/" + BLOG + "/";
    }

    /** The posts of a view as an Atom feed (ticket #10), beside the page with all posts: {@code …/blog/feed.xml}. */
    public String feed(final String view) {
        return this.blog(view) + FEED;
    }

    /** Search page of a view: {@code …/search/}, its index next to it ({@code …/search/index.json}). */
    public String search(final String view) {
        return this.prefix(view) + "/" + SEARCH + "/";
    }

    /** Static page after sending a form: {@code …/form/<id>/sent/} (thank you) or {@code …/form/<id>/failed/}. */
    public String formResult(final UUID formId, final String view, final boolean sent) {
        return this.prefix(view) + "/" + FORM + "/" + formId + (sent ? "/sent/" : "/failed/");
    }

    /** The page to sign up for a date (ticket #31): {@code …/registration/<event id>/}. */
    public String registration(final UUID eventId, final String view) {
        return this.prefix(view) + "/" + REGISTRATION + "/" + eventId + "/";
    }

    /**
     * The past dates of an events block: {@code …/archive/<page id>/} for the first block of the page that has them, {@code …/archive/<page id>/2/}
     * for a second one — apart from the pages, so no page can take its address.
     */
    public String archive(final String pageId, final int number, final String view) {
        final String path = this.prefix(view) + "/" + ARCHIVE + "/" + pageId + "/";
        if (number == 1) {
            return path;
        }
        return path + number + "/";
    }

    /**
     * One month of an events block as a table (ticket #32): {@code …/month/<page id>/2026-12/}, for a second block of the page
     * {@code …/month/<page id>/2/2026-12/} — counted as {@link #archive}.
     */
    public String month(final String pageId, final int number, final String view, final YearMonth month) {
        String path = this.prefix(view) + "/" + MONTH + "/" + pageId + "/";
        if (number > 1) {
            path = path + number + "/";
        }
        return path + month + "/";
    }

    /** The dates of an events block to subscribe to (ticket #32): {@code …/ical/<page id>.ics}, for a second block {@code …/ical/<page id>-2.ics}. */
    public String ical(final String pageId, final int number, final String view) {
        String name = pageId;
        if (number > 1) {
            name = name + "-" + number;
        }
        return this.prefix(view) + "/" + ICAL + "/" + name + ".ics";
    }

    /** A page of the registration beside the dates: {@code …/registration/sent/}, {@code …/registration/confirm/} … */
    public String registration(final RegistrationPage page, final String view) {
        return this.prefix(view) + "/" + REGISTRATION + "/" + page.segment() + "/";
    }

    private String prefix(final String view) {
        final String language = Languages.base(view);
        String prefix = language.equals(this.defaultLanguage) ? "" : "/" + language.toLowerCase(Locale.ROOT);
        if (Languages.isEasy(view)) {
            prefix += "/" + this.easySegment.apply(language);
        }
        return prefix;
    }
}
