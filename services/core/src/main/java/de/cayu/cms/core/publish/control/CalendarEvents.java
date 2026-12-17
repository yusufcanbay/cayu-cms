package de.cayu.cms.core.publish.control;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import de.cayu.cms.core.common.Languages;
import de.cayu.cms.core.event.control.RegistrationPlaces;
import de.cayu.cms.core.event.entity.Event;
import de.cayu.cms.core.event.entity.EventRegistration;
import de.cayu.cms.core.event.entity.EventRegistrationSetup;
import de.cayu.cms.core.event.entity.EventRepeat;
import de.cayu.cms.core.event.entity.RepeatEvery;

/**
 * The dates of the calendar (ticket #32) as an events block shows them: each repeated date once per day it comes again, in the shape of the block's
 * own list ({@code date}, {@code until} = last day, {@code from}, {@code to}, texts per view) — so the block shows both the same way.
 */
public final class CalendarEvents {

    /** The block field that says where its dates come from, and its values. */
    static final String SOURCE = "source";
    static final String CATEGORIES = "categories";
    static final String COUNT = "count";
    /** Set for the template: the dates come from the calendar. */
    static final String CALENDAR = "calendar";
    /** The keys of one date in the block's list (events.json). */
    static final String ID = "id";
    static final String DATE = "date";
    static final String UNTIL = "until";
    static final String FROM = "from";
    static final String TO = "to";
    static final String TITLE = "title";
    private static final String PLACE = "place";
    private static final String NOTE = "note";
    /** Not released yet: only the editor preview gets such a date, and marks it. */
    private static final String DRAFT = "draft";
    /** The page to sign up for the date (ticket #31) — null without registration. */
    private static final String REGISTER_HREF = "registerHref";
    /** Places still free on the day of the entry — null without registration; 0: booked out, the page to sign up is not offered. */
    private static final String PLACES_FREE = "placesFree";
    /** Full, but the waiting list is open: the link to sign up stays (ticket #42). */
    private static final String WAITLIST = "waitlist";

    private CalendarEvents() {
    }

    /**
     * One date of the calendar, as the generator needs it — loaded once per website build. {@code modified}: when it was changed last (the iCal file
     * names it, so calendars see a change); null for a date of a website template.
     */
    public record CalendarEvent(String id, LocalDate start, LocalDate end, LocalTime from, LocalTime to, RepeatEvery every, LocalDate repeatUntil,
                                Map<String, String> titles, Map<String, String> places, Map<String, String> notes, Set<String> categories,
                                boolean draft, Registration registration, Instant modified) {

        /** A date as it is, without places taken — enough to know its days. */
        public static CalendarEvent of(final Event event) {
            return of(event, List.of());
        }

        /** A date with the {@code confirmed} registrations of it counted against its places (ticket #31). */
        public static CalendarEvent of(final Event event, final List<EventRegistration> confirmed) {
            final EventRepeat repeat = event.getRepeat();
            RepeatEvery every = null;
            LocalDate until = null;
            if (repeat != null) {
                every = repeat.getEvery();
                until = repeat.getUntil();
            }
            final Set<String> categories = Set.copyOf(event.getCategories().stream().map(String::valueOf).toList());
            final CalendarEvent plain = new CalendarEvent(event.getId().toString(), event.getStartDate(), event.getEndDate(), event.getStartTime(),
                    event.getEndTime(), every, until, Map.copyOf(event.getTitles()), Map.copyOf(event.getPlaces()), Map.copyOf(event.getNotes()), categories,
                    !event.isPublished(), null, event.getDateModified());
            final Registration registration = Registration.of(event.getRegistration(), days(plain), confirmed);
            return new CalendarEvent(plain.id(), plain.start(), plain.end(), plain.from(), plain.to(), plain.every(), plain.repeatUntil(), plain.titles(),
                    plain.places(), plain.notes(), plain.categories(), plain.draft(), registration, plain.modified());
        }
    }

    /**
     * Registration for a date (ticket #31) as the generator needs it — null on a date one cannot sign up for. {@code free}: the places still free on
     * each day of the date (all free in a template, which has no registrations); {@code waitlist}: full, one still signs up — onto the waiting list (#42).
     */
    public record Registration(int places, int personsMax, boolean daysSelectable, boolean waitlist, LocalDate lastDay, Map<LocalDate, Integer> free) {

        static Registration of(final EventRegistrationSetup setup, final List<LocalDate> days, final List<EventRegistration> confirmed) {
            if (setup == null) {
                return null;
            }
            final Map<LocalDate, Integer> free = RegistrationPlaces.free(setup, days, confirmed);
            return new Registration(setup.getPlaces(), setup.getPersonsMax(), setup.isDaysSelectable(), setup.isWaitlist(), setup.getLastDay(),
                    Map.copyOf(free));
        }

        /** Places free on {@code day} — all of them on a day not counted. */
        public int freeOn(final LocalDate day) {
            return this.free.getOrDefault(day, this.places);
        }
    }

    /** Whether the block shows dates of the calendar — blocks made before it have no source and keep their own list. */
    static boolean fromCalendar(final Map<String, Object> data) {
        return CALENDAR.equals(data.get(SOURCE));
    }

    /**
     * The dates of these categories (none chosen: all), each repeated one once per day, as entries of the block's list — their texts in {@code view},
     * else in its language, else in the main language of the website (a date typed in one language still shows everywhere).
     */
    static List<Map<String, Object>> entries(final List<CalendarEvent> events, final Set<String> categories, final String view, final String mainLanguage,
                                             final SitePaths paths) {
        final List<Map<String, Object>> entries = new ArrayList<>();
        for (final CalendarEvent event : events) {
            if (!categories.isEmpty() && event.categories().stream().noneMatch(categories::contains)) {
                continue;
            }
            for (final LocalDate day : days(event)) {
                entries.add(entry(event, day, view, mainLanguage, paths));
            }
        }
        return entries;
    }

    /** The days a date is on: its first day, and for a repeated one every week or month after it up to its last time. */
    public static List<LocalDate> days(final CalendarEvent event) {
        if (event.every() == null) {
            return List.of(event.start());
        }
        final List<LocalDate> days = new ArrayList<>();
        // counted from the first day each time: the 31st of a month stays the last day of shorter months, not the 28th from February on
        for (int step = 0; ; step++) {
            final LocalDate day = switch (event.every()) {
                case WEEKLY -> event.start().plusWeeks(step);
                case MONTHLY -> event.start().plusMonths(step);
            };
            if (day.isAfter(event.repeatUntil())) {
                return days;
            }
            days.add(day);
        }
    }

    private static Map<String, Object> entry(final CalendarEvent event, final LocalDate day, final String view, final String mainLanguage,
                                             final SitePaths paths) {
        final Map<String, Object> entry = new LinkedHashMap<>();
        entry.put(ID, event.id());
        entry.put(DATE, day.toString());
        // every key of the block's list, empty ones as null — as the template gets them from a list typed in the block
        entry.put(UNTIL, orNull(event.end()));
        entry.put(FROM, clockOrNull(event.from()));
        entry.put(TO, clockOrNull(event.to()));
        entry.put(TITLE, text(event.titles(), view, mainLanguage));
        entry.put(PLACE, text(event.places(), view, mainLanguage));
        entry.put(NOTE, text(event.notes(), view, mainLanguage));
        entry.put(DRAFT, event.draft());
        // a draft has no page to sign up yet: it is made with the website once the date is online
        String register = null;
        Integer free = null;
        boolean waitlist = false;
        if (event.registration() != null && !event.draft()) {
            free = event.registration().freeOn(day);
            waitlist = event.registration().waitlist();
            if (free > 0 || waitlist) {
                register = paths.registration(UUID.fromString(event.id()), view);
            }
        }
        entry.put(REGISTER_HREF, register);
        entry.put(PLACES_FREE, free);
        entry.put(WAITLIST, waitlist);
        return entry;
    }

    static String text(final Map<String, String> texts, final String view, final String mainLanguage) {
        String text = texts.get(view);
        if (text == null) {
            text = texts.get(Languages.base(view));
        }
        if (text == null) {
            text = texts.get(mainLanguage);
        }
        if (text == null) {
            return "";
        }
        return text;
    }

    private static String orNull(final LocalDate day) {
        if (day == null) {
            return null;
        }
        return day.toString();
    }

    private static String clockOrNull(final LocalTime time) {
        if (time == null) {
            return null;
        }
        return clock(time);
    }

    /** {@code HH:MM}, as the block's own list keeps a time. */
    public static String clock(final LocalTime time) {
        return String.format("%02d:%02d", time.getHour(), time.getMinute());
    }
}
