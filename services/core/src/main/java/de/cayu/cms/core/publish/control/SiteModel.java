package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.quarkus.qute.TemplateData;

import de.cayu.cms.core.address.control.AddressBook;
import de.cayu.cms.core.component.control.MediaKind;
import de.cayu.cms.core.content.entity.PageType;
import de.cayu.cms.core.country.boundary.CountryDto;
import de.cayu.cms.core.event.boundary.RegistrationSettingsDto;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/**
 * Detached snapshot of everything the generator needs, loaded in one database session. Everything per
 * language view ({@code "de"}, {@code "de-x-easy"}, {@code "en"} …). {@code footerTexts}: the short text of the footer
 * with columns, per view; {@code addresses}: those the contact boxes show, the main one (the footer's) first;
 * {@code searchEngines}: whether search engines may take up the website (robots.txt, {@code noindex}).
 */
public record SiteModel(
        long sequence,
        String theme,
        String siteName,
        boolean searchEngines,
        String defaultLanguage,
        List<PageView> pages,
        Map<String, String> homeHrefs,
        Map<String, List<MenuLink>> mainMenus,
        Map<String, List<MenuLink>> footerMenus,
        Map<String, MediaFile> media,
        DesignDto design,
        Map<String, FormData> forms,
        Map<String, List<PostLink>> posts,
        Map<String, String> footerTexts,
        String signLanguagePageId,
        SiteCountry country,
        AddressBook addresses,
        // the frame for other programs under the same domain (assets/frame-<lang>.json) — only when switched on (FrameSettings)
        boolean frames,
        // the pages of the legal texts for such a program (assets/legal-<lang>.json) by kind (terms, withdrawal, privacy) — empty when off
        Map<String, String> legalPages,
        // the dates of the calendar (ticket #32), the earliest first: those online — in the editor preview the drafts too
        List<CalendarEvents.CalendarEvent> events,
        // the settings of the registration for dates (ticket #31): how long the people are kept and the privacy page the form links to
        RegistrationSettingsDto registration,
        // the HTML of the blocks of programs next to CaYu (ExtensionContent), cleaned, by block and view (ExtensionContent.key) — empty while the frame
        // for other programs is off; a block without HTML here is left out
        Map<String, String> extensions,
        // the links of programs next to CaYu in the header of the website (e.g. "Shop" beside "Suche") — empty while the frame is off
        List<ExtensionLink> extensionLinks,
        // the links to the website's social media profiles in the footer (ticket #28), in their order
        List<SocialLinkDto> social,
        // the blocks of the footer (ticket #45) in their order, ready for every view — the editor preview shows the draft, the website what is online
        List<FooterPart> footer,
        // how many columns the footer has side by side on wide screens: 1 to FooterColumns.MAX, FooterColumns.NONE for as many as fit
        int footerColumns,
        // the colour of the footer: light like the page, dark (M3 inverse surface) or black — chosen in the editor, online with the footer
        FooterTone footerTone
) {

    /**
     * A block of the footer: {@code id} as stored (the editor finds it by it), {@code texts} its text per view (footer-text), {@code links} its links per view (footer-links,
     * footer-button: pages as far as they are online in the view, the legal notice and privacy policy added where missing), {@code data}/{@code options} as stored.
     */
    public record FooterPart(String id, String type, JsonNode data, JsonNode options, Map<String, String> texts, Map<String, List<MenuLink>> links) {
    }

    /** A link of a program next to CaYu in the header: its name per language, a path on the same website, one of the website icons (or none). */
    public record ExtensionLink(Map<String, String> name, String href, String icon) {
    }

    /** The same website with the HTML of the blocks of programs next to CaYu and their links in the header. */
    public SiteModel withExtensions(final Map<String, String> html, final List<ExtensionLink> links) {
        return new SiteModel(this.sequence, this.theme, this.siteName, this.searchEngines, this.defaultLanguage, this.pages, this.homeHrefs, this.mainMenus,
                this.footerMenus, this.media, this.design, this.forms, this.posts, this.footerTexts, this.signLanguagePageId, this.country, this.addresses,
                this.frames, this.legalPages, this.events, this.registration, html, links, this.social, this.footer, this.footerColumns,
                this.footerTone);
    }

    /**
     * What the templates take from the country of the website: phone links that work from abroad
     * ({@code countryCode}, {@code trunkPrefix}, see telHref) and whether the city comes before the postal code.
     */
    @TemplateData
    public record SiteCountry(String code, String countryCode, String trunkPrefix, boolean cityFirst) {

        public static SiteCountry of(final CountryDto country) {
            return new SiteCountry(country.code(), country.phone().countryCode(), country.phone().trunkPrefix(),
                    country.addressOrder() == CountryDto.AddressOrder.CITY_FIRST);
        }

        /**
         * How dates and times are written: the language of the page in this country — English in Germany is {@code en-DE}
         * ("4 November 2026", "17:00"), in the USA {@code en-US} ("November 4, 2026", "5:00 PM"). A language that names
         * its region itself ({@code en-GB}, {@code pt-BR}) keeps it.
         */
        public Locale locale(final String language) {
            final Locale locale = Locale.forLanguageTag(language);
            return locale.getCountry().isEmpty() ? new Locale.Builder().setLocale(locale).setRegion(this.code).build() : locale;
        }
    }

    /** A published post in one view, for lists ("latest posts", blog index); per view sorted newest first. */
    public record PostLink(String pageId, String title, String description, String href, LocalDate date) {
    }

    /** A form for rendering: definition with texts per view. */
    public record FormData(String id, JsonNode definition) {
    }

    /**
     * An uploaded medium; {@code altTexts} per view, {@code variantWidths} = smaller versions, {@code webp} = there is a
     * WebP of every size up to 1600 px.
     */
    public record MediaFile(String id, String fileName, String mimeType, Integer width, Integer height,
                            List<Integer> variantWidths, boolean webp, JsonNode altTexts) {

        public boolean isImage() {
            return MediaKind.IMAGE.matches(this.mimeType);
        }

        /** A drawing — only ever the logo, shown as itself. */
        public boolean isSvg() {
            return MediaKind.SVG_TYPE.equals(this.mimeType);
        }
    }

    /**
     * One published page in one view. {@code blocks} are already filtered for the view ("show").
     * {@code easyHref}/{@code normalHref}: link to the easy-language / normal version of this page, if any.
     * {@code lead}: the short text of a post, typed below its title (null for pages); {@code description}: the lead,
     * else the beginning of the text (search engines, search, list of posts).
     */
    public record PageView(String pageId, PageType type, String view, String htmlLang, String path, String title,
                           String lead, String description, JsonNode blocks, Instant publishedAt, LocalDate postDate,
                           List<Alternate> alternates,
                           List<LanguageLink> languageLinks, String easyHref, String normalHref) {
    }

    /** {@code <link rel="alternate" hreflang>} — path relative to the site root. */
    public record Alternate(String hreflang, String path) {
    }

    /** Entry of the language switcher; {@code label} is the language's own name, e.g. "English". */
    public record LanguageLink(String language, String label, String href, boolean current) {
    }

    /**
     * Entry of a menu; {@code pageId} the page it leads to (null for a link — the editor opens that page), {@code icon}
     * the SVG of its icon (null without), {@code children} its sub entries (main menu, up to three levels), {@code button}:
     * shown as a button. {@code position}: its place in the stored menu (all entries, in order) — the editor moves it by that.
     */
    @TemplateData
    public record MenuLink(String label, String href, String pageId, String icon, List<MenuLink> children, boolean button,
                           int position) {

        /** Whether one of the entries below (any level) is this page — the entry is then marked as the current section. */
        public boolean leadsTo(final String path) {
            return this.children.stream().anyMatch(child -> child.href().equals(path) || child.leadsTo(path));
        }
    }
}
