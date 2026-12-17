package de.cayu.cms.core.publish.control;

import tools.jackson.databind.JsonNode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.common.QrCodes;
import de.cayu.cms.core.component.control.Components;
import de.cayu.cms.core.content.control.BlockJson;

/**
 * The calendars to subscribe to (ticket #32): an events block that shows the calendar and has "subscribe" switched on gets an iCal file of its dates
 * ({@code …/ical/<page id>.ics}), linked below its list with the address to copy into a calendar app
 * and a QR code of it for the phone ({@code …/ical/<page id>.svg}). Made with the website, every night too.
 */
@ApplicationScoped
public class IcalFiles {

    /** The field of an events block that switches the file on, and what the template of the block gets for it: the link and the full address. */
    static final String SUBSCRIBE = "subscribe";
    static final String ICAL_HREF = "icalHref";
    static final String ICAL_URL = "icalUrl";
    static final String ICAL_QR_SRC = "icalQrSrc";
    /** The file ending of the calendar, and of the QR code next to it (same name). */
    private static final String ICS = ".ics";
    private static final String SVG = ".svg";
    /** Scheme of a calendar to subscribe to: the phone camera opens the calendar app with it, which then keeps the dates up to date. */
    private static final String WEBCAL = "webcal";
    /** How far back the file goes: the past year, as the page of past dates — a calendar keeps what it had before anyway. */
    private static final Period KEPT_FOR = Period.ofYears(1);
    private static final String HEADING = "heading";

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    /** Whether a block has a file: an events block showing the calendar, switched on. */
    static boolean wanted(final String type, final JsonNode data) {
        return Components.EVENTS.equals(type) && data != null && CalendarEvents.CALENDAR.equals(data.path(CalendarEvents.SOURCE).asString())
                && data.path(SUBSCRIBE).asBoolean();
    }

    /** The link to the file of a block and its full address, for the template of the block. */
    void link(final Map<String, Object> values, final SiteModel model, final String pageId, final int number, final String view) {
        final String href = SiteViews.paths(model).ical(pageId, number, view);
        values.put(ICAL_HREF, href);
        final String base = SiteViews.baseUrl(this.siteConfig);
        values.put(ICAL_URL, base + href);
        values.put(ICAL_QR_SRC, qrPath(href));
    }

    /** The QR code lies next to the file: {@code /ical/<id>.ics} → {@code /ical/<id>.svg}. */
    static String qrPath(final String icalPath) {
        return icalPath.substring(0, icalPath.length() - ICS.length()) + SVG;
    }

    /** https://schule.example/ical/x.ics → webcal://schule.example/ical/x.ics, for the QR code. */
    static String webcal(final String url) {
        final URI uri = URI.create(url);
        return WEBCAL + url.substring(uri.getScheme().length());
    }

    void render(final SiteModel model, final Map<String, byte[]> files) {
        final SitePaths paths = SiteViews.paths(model);
        final String base = SiteViews.baseUrl(this.siteConfig);
        final String host = URI.create(base).getHost();
        for (final SiteModel.PageView page : model.pages()) {
            int number = 0;
            for (final JsonNode block : page.blocks()) {
                final JsonNode data = block.get(BlockJson.DATA);
                if (!wanted(block.path(BlockJson.TYPE).asString(), data)) {
                    continue;
                }
                number++;
                try {
                    final String name = name(model, data, page.view());
                    final LocalDate from = this.siteClock.today().minus(KEPT_FOR);
                    final IcalFile.Calendar calendar = new IcalFile.Calendar(name, base + page.path(), host, this.siteClock.zone(), page.view(),
                            model.defaultLanguage(), from);
                    final Map<String, Object> values = this.categories(data);
                    final String file = IcalFile.of(model.events(), BlockTemplates.categoriesOf(values), calendar);
                    final String path = paths.ical(page.pageId(), number, page.view());
                    files.put(path.substring(1), file.getBytes(StandardCharsets.UTF_8));
                    final String qr = QrCodes.svg(webcal(base + path));
                    files.put(qrPath(path).substring(1), qr.getBytes(StandardCharsets.UTF_8));
                } catch (final RuntimeException exception) {
                    // as with a block: one broken calendar never takes the whole website down
                    Log.warnf("calendar of block '%s' could not be made, skipped (page %s): %s", block.path(BlockJson.ID).asString(), page.path(),
                            exception.getMessage());
                }
            }
        }
    }

    /** The categories of the block, as BlockTemplates reads them from its values. */
    private Map<String, Object> categories(final JsonNode data) {
        final List<String> chosen = new ArrayList<>();
        data.path(CalendarEvents.CATEGORIES).forEach(id -> chosen.add(id.asString()));
        return Map.of(CalendarEvents.CATEGORIES, chosen);
    }

    /** "Grundschule Am Park: Elternabende" — the website and the heading of the block, as the calendar app lists it. */
    private static String name(final SiteModel model, final JsonNode data, final String view) {
        final JsonNode heading = data.path(HEADING);
        String text = heading.path(view).asString("");
        if (text.isBlank() && Languages.isEasy(view)) {
            text = heading.path(Languages.base(view)).asString("");
        }
        if (text.isBlank()) {
            return model.siteName();
        }
        return model.siteName() + ": " + text;
    }
}
