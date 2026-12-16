import { EVENT_STATUS } from '../../../shared/contracts.js';

/** Length of "HH:MM" — the server sends "18:00:00", the time field shows minutes. */
const MINUTES = 5;
/** A new registration (ticket #31): one person per registration, single days of a repeated date may be chosen. */
const REGISTRATION_DEFAULTS = { registration: false, places: '', personsMax: '1', daysSelectable: true, waitlist: false, lastDay: '' };
/** The parts of a date typed per language view. */
export const TEXT_FIELDS = ['title', 'place', 'note'];

const emptyTexts = (views) => Object.fromEntries(views.map(view => [view, { title: '', place: '', note: '' }]));

/** A new date on a day (YYYY-MM-DD), as a draft: one day, no time, a draft, no category. */
export function emptyDraft(views, day) {
    return { id: null, startDate: day, endDate: '', startTime: '', endTime: '', repeat: '', until: '', texts: emptyTexts(views), categories: [],
        status: EVENT_STATUS.DRAFT, ...REGISTRATION_DEFAULTS };
}

/** A date of the server as a draft of the dialog: empty strings where the server has nothing. */
export function draftOf(event, views) {
    const texts = emptyTexts(views);
    for (const view of new Set([...views, ...Object.keys(event.titles)])) {
        texts[view] = { title: event.titles[view] ?? '', place: event.places?.[view] ?? '', note: event.notes?.[view] ?? '' };
    }
    return { id: event.id, startDate: event.startDate, endDate: event.endDate ?? '', startTime: (event.startTime ?? '').slice(0, MINUTES),
        endTime: (event.endTime ?? '').slice(0, MINUTES), repeat: event.repeat?.every ?? '', until: event.repeat?.until ?? '', texts,
        categories: [...event.categories], status: event.status, ...registrationDraft(event.registration) };
}

/** The registration of the server as fields of the dialog — without one the defaults, so switching it on starts sensibly. */
function registrationDraft(registration) {
    if (!registration) {
        return { ...REGISTRATION_DEFAULTS };
    }
    return { registration: true, places: String(registration.places), personsMax: String(registration.personsMax),
        daysSelectable: registration.daysSelectable, waitlist: Boolean(registration.waitlist), lastDay: registration.lastDay ?? '' };
}

/** What the server gets for the registration: null when it is off. */
function registrationOf(draft) {
    if (!draft.registration) {
        return null;
    }
    return { places: Number(draft.places), personsMax: Number(draft.personsMax), daysSelectable: draft.daysSelectable, waitlist: draft.waitlist,
        lastDay: orNull(draft.lastDay) };
}

const orNull = (value) => (value === '' ? null : value);

/** Texts of one field per view, the empty ones left out. */
function textsOf(draft, field) {
    const result = {};
    for (const [view, texts] of Object.entries(draft.texts)) {
        const text = texts[field].trim();
        if (text) {
            result[view] = text;
        }
    }
    return result;
}

/** What the server gets: null where nothing was typed; without an end the end time stays, without a start time it goes. */
export function toRequest(draft) {
    let repeat = null;
    if (draft.repeat) {
        repeat = { every: draft.repeat, until: draft.until };
    }
    return { startDate: draft.startDate, endDate: orNull(draft.endDate), startTime: orNull(draft.startTime), endTime: orNull(draft.endTime), repeat,
        registration: registrationOf(draft), titles: textsOf(draft, 'title'), places: textsOf(draft, 'place'), notes: textsOf(draft, 'note'), categories: draft.categories, status: draft.status };
}

/** The title in this view, else in the first view the date has. */
export function titleOf(event, view) {
    return event.titles[view] ?? Object.values(event.titles)[0] ?? '';
}

/** The name of a category in this view, else in the first it has. */
export function categoryName(category, view) {
    return category.names[view] ?? Object.values(category.names)[0] ?? '';
}

/** The last day a date is on (YYYY-MM-DD): the end, the last repetition, or the day itself. */
export function lastDay(event) {
    return event.repeat?.until ?? event.endDate ?? event.startDate;
}

/** Over: the last day is before today (both YYYY-MM-DD — compared as text, that is their order). */
export const isPast = (event, today) => lastDay(event) < today;

/** The dates still to come first (earliest first, as the server sends them), then those over (latest first). */
export function splitByToday(events, today) {
    const coming = events.filter(event => !isPast(event, today));
    const past = events.filter(event => isPast(event, today)).reverse();
    return { coming, past };
}

/** Today in the time of the browser as YYYY-MM-DD. */
export function todayOf(now) {
    const month = String(now.getMonth() + 1).padStart(2, '0');
    const day = String(now.getDate()).padStart(2, '0');
    return `${now.getFullYear()}-${month}-${day}`;
}

/** "Fr., 4. Mai 2030, 18:00–20:30" or over several days "4. – 7. Mai 2030": as the browser writes dates in this language. */
export function whenLabel(event, locale) {
    const days = new Intl.DateTimeFormat(locale, { weekday: 'short', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' });
    const start = new Date(`${event.startDate}T00:00:00Z`);
    let label = days.format(start);
    if (event.endDate) {
        label = days.formatRange(start, new Date(`${event.endDate}T00:00:00Z`));
    }
    if (event.startTime) {
        const time = event.startTime.slice(0, MINUTES);
        label += event.endTime ? `, ${time}–${event.endTime.slice(0, MINUTES)}` : `, ${time}`;
    }
    return label;
}

/** A category ticked or unticked in the draft. */
export function toggled(categories, id) {
    return categories.includes(id) ? categories.filter(category => category !== id) : [...categories, id];
}
