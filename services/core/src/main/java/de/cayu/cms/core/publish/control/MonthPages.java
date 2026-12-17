package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.component.control.ComponentRegistry;
import de.cayu.cms.core.component.control.ComponentSchema;
import de.cayu.cms.core.component.control.ComponentValidator;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.control.BlockJson;

/**
 * The months of an events block as tables (ticket #32): an events block that shows the calendar and has "month view" switched on links to a page per
 * month ({@code …/month/<page id>/2026-12/}), from this month up to the last of its dates — a table with the weekdays as column heads and the weeks as
 * row heads, the dates on their days, the months linked to each other. Plain HTML, no script; the list of the block stays the main way. Made with the
 * website, every night too.
 */
@ApplicationScoped
public class MonthPages {

    /** The field of an events block that switches the month view on, and what each of its dates gets for it. */
    static final String MONTH = "month";
    static final String MONTH_HREF = "monthHref";
    /** "2026-12" of "2026-12-15": the month of a date as the entries keep it. */
    private static final int MONTH_LENGTH = 7;
    private static final String TEMPLATE = SiteRenderer.BLOCK_TEMPLATES + "events-month";
    private static final String HEADING = "heading";
    /** "December 2026", in the language and country of the page. */
    private static final String MONTH_PATTERN = "LLLL yyyy";
    private static final String CAPTION = "caption";
    private static final String WEEKDAYS = "weekdays";
    private static final String WEEKS = "weeks";
    private static final String SHORT = "short";
    private static final String LONG = "long";
    private static final String NUMBER = "number";
    private static final String DAYS = "days";
    private static final String IN_MONTH = "inMonth";
    private static final String EVENTS = "events";
    private static final String CLOCK = "clock";
    private static final String PREVIOUS_HREF = "previousHref";
    private static final String NEXT_HREF = "nextHref";
    private static final String BACK_HREF = "backHref";

    @Inject
    SiteThemes themes;

    @Inject
    SiteLayout layout;

    @Inject
    SiteClock siteClock;

    @Inject
    ComponentRegistry componentRegistry;

    @Inject
    ComponentValidator componentValidator;

    @Inject
    ObjectMapper objectMapper;

    /** Whether a block has month pages: an events block showing the calendar, switched on. */
    static boolean wanted(final String type, final JsonNode data) {
        return Components.EVENTS.equals(type) && data != null && CalendarEvents.CALENDAR.equals(data.path(CalendarEvents.SOURCE).asString())
                && data.path(MONTH).asBoolean();
    }

    /**
     * Each date the block lists gets the address of its month ({@code monthHref}, beside "sign up"): the month of its first day — this month for one
     * that began before; none for a date beyond the months there are (MonthGrid.MAX_MONTHS).
     */
    void link(final Map<String, Object> values, final SiteModel model, final SiteModel.PageView page, final int number) {
        if (!(values.get(Components.FIELD_EVENTS) instanceof final List<?> listed)) {
            return;
        }
        final SitePaths paths = SiteViews.paths(model);
        final List<Map<String, Object>> all = CalendarEvents.entries(model.events(), BlockTemplates.categoriesOf(values), page.view(),
                model.defaultLanguage(), paths);
        final YearMonth first = YearMonth.from(this.siteClock.today());
        final List<YearMonth> months = MonthGrid.months(first, all);
        for (final Object item : listed) {
            if (item instanceof final Map<?, ?> event && event.get(CalendarEvents.DATE) != null) {
                YearMonth month = YearMonth.parse(String.valueOf(event.get(CalendarEvents.DATE)).substring(0, MONTH_LENGTH));
                if (month.isBefore(first)) {
                    month = first;
                }
                String href = null;
                if (months.contains(month)) {
                    href = paths.month(page.pageId(), number, page.view(), month);
                }
                @SuppressWarnings("unchecked")
                final Map<String, Object> entry = (Map<String, Object>) event;
                entry.put(MONTH_HREF, href);
            }
        }
    }

    void render(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        final Template template = this.themes.template(theme, TEMPLATE);
        final Optional<ComponentSchema> schema = this.componentRegistry.find(Components.EVENTS);
        if (template == null || schema.isEmpty()) {
            return;
        }
        for (final SiteModel.PageView page : model.pages()) {
            int number = 0;
            for (final JsonNode block : page.blocks()) {
                if (!wanted(block.path(BlockJson.TYPE).asString(), block.get(BlockJson.DATA))) {
                    continue;
                }
                number++;
                try {
                    final ObjectNode data = this.componentValidator.prepareData(schema.get(), block.get(BlockJson.DATA));
                    this.renderMonths(model, layout, template, page, data, number, files);
                } catch (final RuntimeException exception) {
                    // as with a block: one broken month view never takes the whole website down
                    Log.warnf("month view of block '%s' could not be rendered, skipped (page %s): %s", block.path(BlockJson.ID).asString(), page.path(),
                            exception.getMessage());
                }
            }
        }
    }

    private void renderMonths(final SiteModel model, final Template layout, final Template template, final SiteModel.PageView page, final ObjectNode data,
                              final int number, final Map<String, byte[]> files) {
        final Map<String, Object> values = this.objectMapper.convertValue(data, BlockTemplates.MAP);
        final SitePaths paths = SiteViews.paths(model);
        final List<Map<String, Object>> entries = CalendarEvents.entries(model.events(), BlockTemplates.categoriesOf(values), page.view(),
                model.defaultLanguage(), paths);
        final List<YearMonth> months = MonthGrid.months(YearMonth.from(this.siteClock.today()), entries);
        final Locale locale = model.country().locale(page.htmlLang());
        final String heading = heading(data, page.view());
        for (int index = 0; index < months.size(); index++) {
            final YearMonth month = months.get(index);
            final String path = paths.month(page.pageId(), number, page.view(), month);
            final Map<String, Object> table = this.table(month, locale, entries, page.view());
            final String previous = neighbour(months, index - 1, paths, page, number);
            final String next = neighbour(months, index + 1, paths, page, number);
            table.put(PREVIOUS_HREF, previous);
            table.put(NEXT_HREF, next);
            table.put(BACK_HREF, page.path());
            table.put(HEADING, heading);
            final TemplateInstance instance = template.instance()
                    .data(TemplateData.DATA, table)
                    .data(TemplateData.VIEW, page.view())
                    .data(TemplateData.LANG, page.htmlLang());
            // the texts of the website ({site:…}) in the language of the page
            instance.setLocale(Locale.forLanguageTag(page.htmlLang()));
            final String body = instance.render();
            final List<RawString> blocks = List.of(new RawString(body));
            final String title = title(String.valueOf(table.get(CAPTION)), heading);
            final String html = this.layout.layoutInstance(layout, model, page.view(), path, SiteRenderer.PUBLIC)
                    .data(TemplateData.TITLE, title)
                    .data(TemplateData.BLOCKS, blocks)
                    .render();
            files.put(path.substring(1) + SiteRenderer.INDEX_HTML, html.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** What the template of a month gets: the caption, the weekdays in the order of the country, the weeks with their days and dates. */
    private Map<String, Object> table(final YearMonth month, final Locale locale, final List<Map<String, Object>> entries, final String view) {
        final WeekFields weeks = WeekFields.of(locale);
        final Map<String, Object> table = new LinkedHashMap<>();
        final String caption = DateTimeFormatter.ofPattern(MONTH_PATTERN, locale).format(month);
        table.put(CAPTION, caption);
        final List<Map<String, String>> weekdays = new ArrayList<>();
        DayOfWeek weekday = weeks.getFirstDayOfWeek();
        // seven heads, one per day of the week, from the first day of the country on
        for (int count = 0; count < DayOfWeek.values().length; count++) {
            final String shortName = weekday.getDisplayName(TextStyle.SHORT, locale);
            final String longName = weekday.getDisplayName(TextStyle.FULL, locale);
            weekdays.add(Map.of(SHORT, shortName, LONG, longName));
            weekday = weekday.plus(1);
        }
        table.put(WEEKDAYS, weekdays);
        final SiteMessages texts = SiteTexts.messages(Languages.base(view));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final MonthGrid.Week week : MonthGrid.weeks(month, weeks, entries)) {
            final Map<String, Object> row = new LinkedHashMap<>();
            final String label = texts.monthWeek(week.number());
            row.put(TemplateData.LABEL, label);
            final List<Map<String, Object>> days = week.days().stream().map(MonthPages::day).toList();
            row.put(DAYS, days);
            rows.add(row);
        }
        table.put(WEEKS, rows);
        return table;
    }

    private static Map<String, Object> day(final MonthGrid.Day day) {
        final Map<String, Object> cell = new LinkedHashMap<>();
        cell.put(IN_MONTH, day.inMonth());
        cell.put(TemplateData.ISO, day.date().toString());
        cell.put(NUMBER, day.date().getDayOfMonth());
        final List<Map<String, Object>> events = day.events().stream().map(MonthPages::event).toList();
        cell.put(EVENTS, events);
        return cell;
    }

    /** A date on a day: its title, and its time "18:00" or "18:00–20:30" when it has one. */
    private static Map<String, Object> event(final Map<String, Object> entry) {
        final Map<String, Object> shown = new LinkedHashMap<>();
        shown.put(TemplateData.TITLE, entry.get(CalendarEvents.TITLE));
        String clock = null;
        if (entry.get(CalendarEvents.FROM) != null) {
            clock = String.valueOf(entry.get(CalendarEvents.FROM));
            if (entry.get(CalendarEvents.TO) != null) {
                clock = clock + "–" + entry.get(CalendarEvents.TO);
            }
        }
        shown.put(CLOCK, clock);
        return shown;
    }

    /** The page of the month at {@code index}, null before the first and after the last — no link leads nowhere. */
    private static String neighbour(final List<YearMonth> months, final int index, final SitePaths paths, final SiteModel.PageView page, final int number) {
        if (index < 0 || index >= months.size()) {
            return null;
        }
        return paths.month(page.pageId(), number, page.view(), months.get(index));
    }

    /** The heading of the block in the view, the easy one falling back to its language — as the template of the block takes it; "" without one. */
    private static String heading(final ObjectNode data, final String view) {
        final JsonNode heading = data.path(HEADING);
        String text = heading.path(view).asString("");
        if (text.isBlank() && Languages.isEasy(view)) {
            text = heading.path(Languages.base(view)).asString("");
        }
        return text;
    }

    /** "December 2026", with the heading of the block if it has one ("December 2026: Parents' evenings"). */
    private static String title(final String month, final String heading) {
        if (heading.isBlank()) {
            return month;
        }
        return month + ": " + heading;
    }
}
