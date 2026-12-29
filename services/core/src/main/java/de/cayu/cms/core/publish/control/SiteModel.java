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
import de.cayu.cms.core.footer.control.FooterColumns;
import de.cayu.cms.core.footer.control.FooterTone;
import de.cayu.cms.core.setting.boundary.DesignDto;
import de.cayu.cms.core.social.boundary.SocialLinkDto;

/**
 * Detached snapshot of everything the generator needs, loaded in one database session. Everything per
 * language view ({@code "de"}, {@code "de-x-easy"}, {@code "en"} …). {@code footerTexts}: the short text of the footer
 * with columns, per view; {@code addresses}: those the contact boxes show, the main one (the footer's) first;
 * {@code searchEngines}: whether search engines may take up the website (robots.txt, {@code noindex}). A class with a setter per part (not a record:
 * more than twenty parts are not readable as arguments of a constructor); filled once after loading, then only read — copy() for a changed one.
 */
public final class SiteModel {

    private long sequence;
    private String theme;
    private String siteName;
    private boolean searchEngines;
    private String defaultLanguage;
    private List<PageView> pages;
    private Map<String, String> homeHrefs;
    private Map<String, List<MenuLink>> mainMenus;
    private Map<String, List<MenuLink>> footerMenus;
    private Map<String, MediaFile> media;
    private DesignDto design;
    private Map<String, FormData> forms;
    private Map<String, List<PostLink>> posts;
    private Map<String, String> footerTexts;
    private String signLanguagePageId;
    private SiteCountry country;
    private AddressBook addresses;
    /** The frame for other programs under the same domain (assets/frame-<lang>.json) — only when switched on (FrameSettings). */
    private boolean frames;
    /** The pages of the legal texts for such a program (assets/legal-<lang>.json) by kind (terms, withdrawal, privacy) — empty when off. */
    private Map<String, String> legalPages = Map.of();
    /** The dates of the calendar (ticket #32), the earliest first: those online — in the editor preview the drafts too. */
    private List<CalendarEvents.CalendarEvent> events = List.of();
    /** The notes of the pinboard (ticket #55), the newest first, also those over: those online — in the editor preview the drafts too. */
    private List<PinboardNotes.Note> pinboard = List.of();
    /** The settings of the registration for dates (ticket #31): how long the people are kept and the privacy page the form links to. */
    private RegistrationSettingsDto registration;
    /** The HTML of the blocks of programs next to CaYu (ExtensionContent), cleaned, by block and view (ExtensionContent.key) — empty while the frame for other programs is off; a block without HTML here is left out. */
    private Map<String, String> extensions = Map.of();
    /** The links of programs next to CaYu in the header of the website (e.g. "Shop" beside "Suche") — empty while the frame is off. */
    private List<ExtensionLink> extensionLinks = List.of();
    /** The links to the website's social media profiles in the footer (ticket #28), in their order. */
    private List<SocialLinkDto> social = List.of();
    /** The blocks of the footer (ticket #45) in their order, ready for every view — the editor preview shows the draft, the website what is online. */
    private List<FooterPart> footer = List.of();
    /** How many columns the footer has side by side on wide screens: 1 to FooterColumns.MAX, FooterColumns.NONE for as many as fit. */
    private int footerColumns = FooterColumns.NONE;
    /** The colour of the footer: light like the page, dark (M3 inverse surface) or black — chosen in the editor, online with the footer. */
    private FooterTone footerTone = FooterTone.LIGHT;
    /** Own CSS for experts (ticket #20, CustomCss) while switched on, written as assets/custom.css after the theme — null: none. */
    private String customCss;

    public long sequence() {
        return this.sequence;
    }

    public SiteModel setSequence(long sequence) {
        this.sequence = sequence;
        return this;
    }

    public String theme() {
        return this.theme;
    }

    public SiteModel setTheme(final String theme) {
        this.theme = theme;
        return this;
    }

    public String siteName() {
        return this.siteName;
    }

    public SiteModel setSiteName(final String siteName) {
        this.siteName = siteName;
        return this;
    }

    public boolean searchEngines() {
        return this.searchEngines;
    }

    public SiteModel setSearchEngines(boolean searchEngines) {
        this.searchEngines = searchEngines;
        return this;
    }

    public String defaultLanguage() {
        return this.defaultLanguage;
    }

    public SiteModel setDefaultLanguage(final String defaultLanguage) {
        this.defaultLanguage = defaultLanguage;
        return this;
    }

    public List<PageView> pages() {
        return this.pages;
    }

    public SiteModel setPages(final List<PageView> pages) {
        this.pages = pages;
        return this;
    }

    public Map<String, String> homeHrefs() {
        return this.homeHrefs;
    }

    public SiteModel setHomeHrefs(final Map<String, String> homeHrefs) {
        this.homeHrefs = homeHrefs;
        return this;
    }

    public Map<String, List<MenuLink>> mainMenus() {
        return this.mainMenus;
    }

    public SiteModel setMainMenus(final Map<String, List<MenuLink>> mainMenus) {
        this.mainMenus = mainMenus;
        return this;
    }

    public Map<String, List<MenuLink>> footerMenus() {
        return this.footerMenus;
    }

    public SiteModel setFooterMenus(final Map<String, List<MenuLink>> footerMenus) {
        this.footerMenus = footerMenus;
        return this;
    }

    public Map<String, MediaFile> media() {
        return this.media;
    }

    public SiteModel setMedia(final Map<String, MediaFile> media) {
        this.media = media;
        return this;
    }

    public DesignDto design() {
        return this.design;
    }

    public SiteModel setDesign(final DesignDto design) {
        this.design = design;
        return this;
    }

    public Map<String, FormData> forms() {
        return this.forms;
    }

    public SiteModel setForms(final Map<String, FormData> forms) {
        this.forms = forms;
        return this;
    }

    public Map<String, List<PostLink>> posts() {
        return this.posts;
    }

    public SiteModel setPosts(final Map<String, List<PostLink>> posts) {
        this.posts = posts;
        return this;
    }

    public Map<String, String> footerTexts() {
        return this.footerTexts;
    }

    public SiteModel setFooterTexts(final Map<String, String> footerTexts) {
        this.footerTexts = footerTexts;
        return this;
    }

    public String signLanguagePageId() {
        return this.signLanguagePageId;
    }

    public SiteModel setSignLanguagePageId(final String signLanguagePageId) {
        this.signLanguagePageId = signLanguagePageId;
        return this;
    }

    public SiteCountry country() {
        return this.country;
    }

    public SiteModel setCountry(final SiteCountry country) {
        this.country = country;
        return this;
    }

    public AddressBook addresses() {
        return this.addresses;
    }

    public SiteModel setAddresses(final AddressBook addresses) {
        this.addresses = addresses;
        return this;
    }

    public boolean frames() {
        return this.frames;
    }

    public SiteModel setFrames(boolean frames) {
        this.frames = frames;
        return this;
    }

    public Map<String, String> legalPages() {
        return this.legalPages;
    }

    public SiteModel setLegalPages(final Map<String, String> legalPages) {
        this.legalPages = legalPages;
        return this;
    }

    public List<PinboardNotes.Note> pinboard() {
        return this.pinboard;
    }

    public SiteModel setPinboard(final List<PinboardNotes.Note> pinboard) {
        this.pinboard = pinboard;
        return this;
    }

    public List<CalendarEvents.CalendarEvent> events() {
        return this.events;
    }

    public SiteModel setEvents(final List<CalendarEvents.CalendarEvent> events) {
        this.events = events;
        return this;
    }

    public RegistrationSettingsDto registration() {
        return this.registration;
    }

    public SiteModel setRegistration(final RegistrationSettingsDto registration) {
        this.registration = registration;
        return this;
    }

    public Map<String, String> extensions() {
        return this.extensions;
    }

    public SiteModel setExtensions(final Map<String, String> extensions) {
        this.extensions = extensions;
        return this;
    }

    public List<ExtensionLink> extensionLinks() {
        return this.extensionLinks;
    }

    public SiteModel setExtensionLinks(final List<ExtensionLink> extensionLinks) {
        this.extensionLinks = extensionLinks;
        return this;
    }

    public List<SocialLinkDto> social() {
        return this.social;
    }

    public SiteModel setSocial(final List<SocialLinkDto> social) {
        this.social = social;
        return this;
    }

    public List<FooterPart> footer() {
        return this.footer;
    }

    public SiteModel setFooter(final List<FooterPart> footer) {
        this.footer = footer;
        return this;
    }

    public int footerColumns() {
        return this.footerColumns;
    }

    public SiteModel setFooterColumns(int footerColumns) {
        this.footerColumns = footerColumns;
        return this;
    }

    public FooterTone footerTone() {
        return this.footerTone;
    }

    public SiteModel setFooterTone(final FooterTone footerTone) {
        this.footerTone = footerTone;
        return this;
    }

    public String customCss() {
        return this.customCss;
    }

    public SiteModel setCustomCss(final String customCss) {
        this.customCss = customCss;
        return this;
    }

    /** The same website once more, its own object: what is set on the copy does not change this one (a model used for many previews). */
    public SiteModel copy() {
        final SiteModel copy = new SiteModel();
        copy.sequence = this.sequence;
        copy.theme = this.theme;
        copy.siteName = this.siteName;
        copy.searchEngines = this.searchEngines;
        copy.defaultLanguage = this.defaultLanguage;
        copy.pages = this.pages;
        copy.homeHrefs = this.homeHrefs;
        copy.mainMenus = this.mainMenus;
        copy.footerMenus = this.footerMenus;
        copy.media = this.media;
        copy.design = this.design;
        copy.forms = this.forms;
        copy.posts = this.posts;
        copy.footerTexts = this.footerTexts;
        copy.signLanguagePageId = this.signLanguagePageId;
        copy.country = this.country;
        copy.addresses = this.addresses;
        copy.frames = this.frames;
        copy.legalPages = this.legalPages;
        copy.events = this.events;
        copy.pinboard = this.pinboard;
        copy.registration = this.registration;
        copy.extensions = this.extensions;
        copy.extensionLinks = this.extensionLinks;
        copy.social = this.social;
        copy.footer = this.footer;
        copy.footerColumns = this.footerColumns;
        copy.footerTone = this.footerTone;
        copy.customCss = this.customCss;
        return copy;
    }
    /**
     * A block of the footer: {@code id} as stored (the editor finds it by it), {@code texts} its text per view (footer-text), {@code links} its links per view (footer-links,
     * footer-button: pages as far as they are online in the view, the legal notice and privacy policy added where missing), {@code data}/{@code options} as stored.
     */
    public record FooterPart(String id, String type, JsonNode data, JsonNode options, Map<String, String> texts, Map<String, List<MenuLink>> links) {
    }

    /** A link of a program next to CaYu in the header: its name per language, a path on the same website, one of the website icons (or none). */
    public record ExtensionLink(Map<String, String> name, String href, String icon) {
    }

    /** The same website with the HTML of the blocks of programs next to CaYu and their links in the header — a copy, this one stays as it is. */
    public SiteModel withExtensions(final Map<String, String> html, final List<ExtensionLink> links) {
        return this.copy().setExtensions(html).setExtensionLinks(links);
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
