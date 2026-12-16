package de.cayu.cms.core.publish.control;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import io.quarkus.logging.Log;
import io.quarkus.qute.RawString;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.event.control.RegistrationPlaces;

/**
 * The pages of the registration for dates (ticket #31), written with the website: per view the page to sign up for each date online with
 * registration ({@code …/registration/<id>/}) and the pages beside them ({@link RegistrationPage}). The pages with a button get the secret of the
 * link from the server when it hands them out ({@link #withToken}) — everything else stays a plain file.
 */
@ApplicationScoped
public class RegistrationPages {

    /** The theme's template for the form and the buttons — a theme builds on "basis", which has it. */
    static final String TEMPLATE = "registration";
    /** What the template shows: the form of a date or a button behind a link. */
    private static final String KIND = "kind";
    private static final String FORM = "form";
    private static final String BUTTON_KIND = "action";
    private static final String WHEN = "when";
    private static final String PLACE = "place";
    private static final String CLOSED = "closed";
    private static final String PERSONS_MAX = "personsMax";
    private static final String CHOOSING = "choosing";
    private static final String DAYS = "days";
    /** Places still free: of the whole date, or (on a day) of that day; booked out = no place left. */
    private static final String FREE = "free";
    private static final String FULL = "full";
    /** Full, the form stays: whoever signs up waits for a place (ticket #42). */
    private static final String WAITLIST = "waitlist";
    private static final String KEEP_DAYS = "keepDays";
    /** The privacy page in the view of the form (RegistrationSettings) — missing when none is chosen or it is not online in this view. */
    private static final String PRIVACY_HREF = "privacyHref";
    private static final String TOKEN = "token";
    private static final String BUTTON = "button";
    private static final String DATA = "registration";
    /** Where the forms and buttons send to (PublicRegistrationResource). */
    public static final String ACTION = "/api/registration/";
    public static final String CONFIRM = "confirm";
    public static final String CANCEL = "cancel";

    @Inject
    SiteLayout layout;

    @Inject
    SiteThemes themes;

    @Inject
    SiteConfig siteConfig;

    @Inject
    SiteClock siteClock;

    void render(final SiteModel model, final String theme, final Template layout, final Map<String, byte[]> files) {
        final Template body = this.themes.template(theme, TEMPLATE);
        if (body == null) {
            return;
        }
        final SitePaths paths = SiteViews.paths(model);
        for (final String view : model.homeHrefs().keySet()) {
            final RegistrationMessages texts = SiteTexts.registration(Languages.base(view));
            for (final RegistrationPage page : RegistrationPage.values()) {
                final String html = switch (page) {
                    case SENT -> this.notice(model, layout, view, texts.sentTitle(), texts.sentText());
                    case FAILED -> this.notice(model, layout, view, texts.failedTitle(), texts.failedText());
                    case FULL -> this.notice(model, layout, view, texts.fullTitle(), texts.fullText());
                    case CLOSED -> this.notice(model, layout, view, texts.closedTitle(), texts.closedText());
                    case CONFIRMED -> this.notice(model, layout, view, texts.confirmedTitle(), texts.confirmedText());
                    case WAITING -> this.notice(model, layout, view, texts.waitingTitle(), texts.waitingText());
                    case CANCELLED -> this.notice(model, layout, view, texts.cancelledTitle(), texts.cancelledText());
                    case INVALID -> this.notice(model, layout, view, texts.invalidTitle(), texts.invalidText());
                    case CONFIRM -> this.button(model, layout, body, view, paths.registration(page, view), texts.confirmTitle(),
                            texts.confirmText(), texts.confirmButton(), ACTION + CONFIRM);
                    case CANCEL -> this.button(model, layout, body, view, paths.registration(page, view), texts.cancelTitle(),
                            texts.cancelText(), texts.cancelButton(), ACTION + CANCEL);
                };
                files.put(paths.registration(page, view).substring(1) + SiteRenderer.INDEX_HTML, utf8(html));
            }
            for (final CalendarEvents.CalendarEvent event : model.events()) {
                if (event.registration() != null && !event.draft()) {
                    final String path = paths.registration(UUID.fromString(event.id()), view);
                    files.put(path.substring(1) + SiteRenderer.INDEX_HTML, utf8(this.form(model, layout, body, view, path, event)));
                }
            }
        }
    }

    /**
     * The page with the button of {@code page} in {@code view} as the website has it now, the secret of the link put in — empty if there is no such
     * file (a website made before, a view switched off since).
     */
    public Optional<String> withToken(final RegistrationPage page, final String view, final String defaultLanguage, final String token) {
        final String path = SitePaths.of(defaultLanguage).registration(page, view);
        final Path file = this.siteConfig.dir().resolve(SiteWriter.CURRENT).resolve(path.substring(1) + SiteRenderer.INDEX_HTML);
        try {
            return Optional.of(Files.readString(file).replace(RegistrationPage.TOKEN, token));
        } catch (final IOException exception) {
            Log.warnf("registration page %s for view %s not found", page, view);
            return Optional.empty();
        }
    }

    private String form(final SiteModel model, final Template layout, final Template body, final String view, final String path,
                        final CalendarEvents.CalendarEvent event) {
        final LocalDate today = this.siteClock.today();
        final Locale locale = model.country().locale(Languages.base(view));
        final DateTimeFormatter written = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
        final List<LocalDate> coming = CalendarEvents.days(event).stream().filter(day -> !day.isBefore(today)).toList();
        final CalendarEvents.Registration registration = event.registration();
        final List<Map<String, Object>> days = new ArrayList<>();
        coming.forEach(day -> days.add(Map.of(TemplateData.ISO, day.toString(), TemplateData.LABEL, written.format(day), FREE, registration.freeOn(day),
                FULL, registration.freeOn(day) < 1)));
        final boolean closed = coming.isEmpty() || !RegistrationPlaces.withinDeadline(registration.lastDay(), today);
        final boolean choosing = registration.daysSelectable() && coming.size() > 1;
        // the whole series: the fewest free places of its days count; days to choose: booked out only when every day is
        final int fewest = coming.stream().mapToInt(registration::freeOn).min().orElse(0);
        final int most = coming.stream().mapToInt(registration::freeOn).max().orElse(0);
        boolean full = fewest < 1;
        if (choosing) {
            full = most < 1;
        }
        final String title = CalendarEvents.text(event.titles(), view, model.defaultLanguage());
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put(KIND, FORM);
        data.put(TemplateData.ACTION, ACTION + event.id());
        data.put(WHEN, this.when(event, coming, written));
        data.put(PLACE, CalendarEvents.text(event.places(), view, model.defaultLanguage()));
        data.put(CLOSED, closed);
        data.put(PERSONS_MAX, registration.personsMax());
        data.put(CHOOSING, choosing);
        data.put(FULL, full);
        data.put(WAITLIST, registration.waitlist());
        data.put(FREE, fewest);
        data.put(DAYS, days);
        data.put(KEEP_DAYS, model.registration().keepDays());
        final String privacyPage = model.registration().privacyPage() == null ? null : model.registration().privacyPage().toString();
        final SiteModel.PageView privacy = privacyPage == null ? null : SiteViews.pageIn(model, privacyPage, view);
        data.put(PRIVACY_HREF, privacy == null ? null : privacy.path());
        final String heading = SiteTexts.registration(Languages.base(view)).heading() + ": " + title;
        return this.page(model, layout, body, view, path, heading, data);
    }

    /** The first coming day (to the last one of a series or of several days), with the time. */
    private String when(final CalendarEvents.CalendarEvent event, final List<LocalDate> coming, final DateTimeFormatter written) {
        if (coming.isEmpty()) {
            return written.format(event.start());
        }
        String text = written.format(coming.getFirst());
        if (event.end() != null) {
            text += " – " + written.format(event.end());
        } else if (coming.size() > 1) {
            text += " – " + written.format(coming.getLast());
        }
        if (event.from() != null) {
            text += ", " + CalendarEvents.clock(event.from());
            if (event.to() != null) {
                text += "–" + CalendarEvents.clock(event.to());
            }
        }
        return text;
    }

    private String button(final SiteModel model, final Template layout, final Template body, final String view, final String path, final String title,
                          final String text, final String button, final String action) {
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put(KIND, BUTTON_KIND);
        data.put(TemplateData.ACTION, action);
        data.put(TemplateData.TEXT, text);
        data.put(BUTTON, button);
        data.put(TOKEN, RegistrationPage.TOKEN);
        return this.page(model, layout, body, view, path, title, data);
    }

    /** A page of the registration — not for search engines: it says nothing a page of the website does not. */
    private String page(final SiteModel model, final Template layout, final Template body, final String view, final String path, final String title,
                        final Map<String, Object> data) {
        final TemplateInstance content = body.instance().data(DATA, data).data(TemplateData.VIEW, view);
        content.setLocale(Locale.forLanguageTag(Languages.base(view)));
        return this.layout.layoutInstance(layout, model, view, path, SiteRenderer.PUBLIC)
                .data(TemplateData.TITLE, title)
                .data(TemplateData.NOINDEX, true)
                .data(TemplateData.BLOCKS, List.of(new RawString(content.render())))
                .render();
    }

    private String notice(final SiteModel model, final Template layout, final String view, final String title, final String text) {
        return this.layout.layoutInstance(layout, model, view, null, SiteRenderer.PUBLIC)
                .data(TemplateData.NOTICE, Map.of(TemplateData.TITLE, title, TemplateData.TEXT, text))
                .render();
    }

    private static byte[] utf8(final String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
