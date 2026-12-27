package de.cayu.cms.core.publish.control;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.time.LocalDate;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.publish.control.SiteRenderer.Mode;

/** The template of one block with everything a block may use: its data and options, the view, the posts, the dates written out. */
@ApplicationScoped
public class BlockTemplates {

    /** The data and options of a block as a map for its template. */
    static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };
    /** The field of an events block that switches its page of past dates on, and what the template gets for it. */
    static final String ARCHIVE = "archive";
    static final String ARCHIVE_HREF = "archiveHref";
    private static final String ARCHIVED = "archived";
    private static final String BACK_HREF = "backHref";
    private static final String HEADING = "heading";
    private static final String NOTE = "note";
    /** How far back the page of past dates goes: a year — a school year, a season of a club; older dates stay in the calendar of the admin. */
    private static final Period ARCHIVED_FOR = Period.ofYears(1);

    @Inject
    ObjectMapper objectMapper;

    @Inject
    SiteClock siteClock;

    /**
     * The data of a block for its template; a donation block with its QR code;
     * the dates of an events block in order, the past ones left out — from the calendar (ticket #32) when the
     * block says so, as many as it shows.
     */
    Map<String, Object> blockValues(final String type, final ObjectNode data, final SiteModel model, final String view, final Locale locale,
                                    final Mode mode) {
        final Map<String, Object> values = this.objectMapper.convertValue(data, MAP);
        if (Components.DONATION.equals(type)) {
            return Donation.shown(values, locale);
        }
        if (!Components.EVENTS.equals(type)) {
            return values;
        }
        final LocalDate today = this.siteClock.today();
        // the template asks for these on every events block: no page of past dates, no calendar file (yet) — SiteRenderer sets them when switched on
        values.put(ARCHIVED, false);
        values.put(ARCHIVE_HREF, null);
        values.put(IcalFiles.ICAL_HREF, null);
        values.put(IcalFiles.ICAL_URL, null);
        values.put(IcalFiles.ICAL_QR_SRC, null);
        // the template marks the dates for the editor by their id (calendar) or by their place in the block's own list
        values.put(CalendarEvents.CALENDAR, CalendarEvents.fromCalendar(values));
        if (!CalendarEvents.fromCalendar(values)) {
            return EventList.upcoming(values, today, locale, mode.edit().isActive());
        }
        values.put(Components.FIELD_EVENTS, CalendarEvents.entries(model.events(), categoriesOf(values), view, model.defaultLanguage(),
                SiteViews.paths(model)));
        // in the editor too only what is still to come: the past dates are changed on the page "Termine"
        final Map<String, Object> prepared = EventList.upcoming(values, today, locale, false);
        if (values.get(CalendarEvents.COUNT) instanceof final Number count && prepared.get(Components.FIELD_EVENTS) instanceof final List<?> events
                && events.size() > count.intValue()) {
            prepared.put(Components.FIELD_EVENTS, List.copyOf(events.subList(0, count.intValue())));
        }
        return prepared;
    }
    /**
     * The data of an events block for its page of past dates: the dates of its categories that ended in the past year, the newest first, without
     * heading and remark (the page has its own title) — {@code archived} tells the template.
     */
    Map<String, Object> archiveValues(final ObjectNode data, final SiteModel model, final String view, final Locale locale, final String backHref) {
        final Map<String, Object> values = this.objectMapper.convertValue(data, MAP);
        final LocalDate today = this.siteClock.today();
        values.put(CalendarEvents.CALENDAR, true);
        values.put(Components.FIELD_EVENTS, CalendarEvents.entries(model.events(), categoriesOf(values), view, model.defaultLanguage(),
                SiteViews.paths(model)));
        values.remove(HEADING);
        values.remove(NOTE);
        final Map<String, Object> archived = EventList.archived(values, today, today.minus(ARCHIVED_FOR), locale);
        archived.put(ARCHIVED, true);
        archived.put(BACK_HREF, backHref);
        return archived;
    }

    /** The categories an events block shows — none: all. */
    static Set<String> categoriesOf(final Map<String, Object> values) {
        final Set<String> categories = new HashSet<>();
        if (values.get(CalendarEvents.CATEGORIES) instanceof final List<?> chosen) {
            chosen.forEach(id -> categories.add(String.valueOf(id)));
        }
        return categories;
    }

    /**
     * Template of one block with everything a block may use: its data and options, the view and its language
     * ({@code lang}), and the posts of the
     * view ({@code posts}, {@code blogHref}; {@code index} = rendered as the blog index itself) and its position on the page
     * ({@code blockNumber}).
     */
    TemplateInstance blockInstance(final Template template, final SiteModel model, final String view,
                                           final String htmlLang, final Mode mode, final Map<String, Object> data,
                                           final Map<String, Object> options, final boolean first, final boolean index, final int number) {
        final TemplateInstance instance = template.instance()
                .data(TemplateData.EDIT, mode.edit())
                .data(TemplateData.DATA, data)
                .data(TemplateData.OPTIONS, options)
                .data(TemplateData.VIEW, view)
                .data(TemplateData.LANG, htmlLang)
                .data(TemplateData.COUNTRY, model.country())
                .data(TemplateData.LOCALE, model.country().locale(htmlLang).toLanguageTag())
                .data(TemplateData.FIRST, first)
                .data(TemplateData.POSTS, this.postsFor(model, view, htmlLang, data))
                .data(TemplateData.BLOG_HREF, SiteViews.paths(model).blog(view))
                .data(TemplateData.INDEX, index)
                .data(TemplateData.BLOCK_NUMBER, number);
        instance.setLocale(Locale.forLanguageTag(htmlLang));
        return instance;
    }
    /**
     * The posts a block shows: those chosen by hand, in their order and only those online in this view
     * ({@code selection = "chosen"}), otherwise all of the view, newest first (the template takes as many as it shows).
     */
    private List<Map<String, Object>> postsFor(final SiteModel model, final String view, final String htmlLang,
                                               final Map<String, Object> data) {
        final List<Map<String, Object>> all = this.postsData(model, view, htmlLang);
        if (data == null || !"chosen".equals(data.get("selection"))) {
            return all;
        }
        final List<?> chosen = data.get(Components.FIELD_POSTS) instanceof final List<?> ids ? ids : List.of();
        final Map<Object, Map<String, Object>> byId = new HashMap<>();
        all.forEach(post -> byId.put(String.valueOf(post.get(TemplateData.PAGE_ID)), post));
        return chosen.stream().map(id -> byId.get(String.valueOf(id))).filter(Objects::nonNull).toList();
    }
    /** Posts of a view for templates: title, link, short description, date (ISO and written out in the language). */
    private List<Map<String, Object>> postsData(final SiteModel model, final String view, final String htmlLang) {
        return model.posts().getOrDefault(view, List.of()).stream()
                .map(post -> {
                    final Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put(TemplateData.PAGE_ID, post.pageId());
                    entry.put(TemplateData.TITLE, post.title());
                    entry.put(TemplateData.DESCRIPTION, post.description());
                    entry.put(TemplateData.HREF, post.href());
                    entry.put(TemplateData.DATE, post.date() != null ? this.dateData(post.date(), model.country().locale(htmlLang)) : null);
                    return entry;
                })
                .toList();
    }
    /** {@code {iso: "2026-10-24", label: "24. Oktober 2026"}} — the label as written in the page language and the country. */
    Map<String, String> dateData(final LocalDate date, final Locale locale) {
        return Map.of(TemplateData.ISO, DateTimeFormatter.ISO_LOCAL_DATE.format(date),
                TemplateData.LABEL, DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(date));
    }
}
