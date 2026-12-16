/** Columns of the CSV, separated by semicolons — what spreadsheets in German-speaking countries open without asking. */
const SEPARATOR = ';';
/** First characters a spreadsheet takes for a formula (CSV injection, OWASP): such a cell gets an apostrophe before it. */
const FORMULA_START = ['=', '+', '-', '@', '\t', '\r'];
/** A byte order mark: spreadsheets read the umlauts as UTF-8. */
const BOM = '\uFEFF';
/** Line ends of CSV (RFC 4180). */
const LINE_END = '\r\n';

/** The title in this view, else in the first the date has. */
export function titleIn(event, view) {
    return event.titles[view] ?? Object.values(event.titles)[0] ?? '';
}

/** The fullest day: how many of the places are taken there — a date of one day has one day. */
export function mostTaken(event) {
    return event.days.reduce((most, day) => Math.max(most, day.taken), 0);
}

/** Every day full. */
export const isFull = (event) => event.days.length > 0 && event.days.every(day => day.taken >= event.places);

/** One cell: in quotes (quotes inside doubled), one that a spreadsheet would run as a formula made plain text. */
function cell(value) {
    let text = String(value ?? '');
    if (FORMULA_START.includes(text.charAt(0))) {
        text = `'${text}`;
    }
    return `"${text.replaceAll('"', '""')}"`;
}

const row = (cells) => cells.map(cell).join(SEPARATOR) + LINE_END;

/**
 * The people of a date as CSV for a spreadsheet: { header: [6 names], allDays: text for "every day", states: { PENDING, CONFIRMED, WAITING },
 * day: (YYYY-MM-DD) → text, time: (ISO instant) → text }.
 */
export function toCsv(details, { header, allDays, states, day, time }) {
    let csv = BOM + row(header);
    for (const entry of details.registrations) {
        const days = entry.days.length ? entry.days.map(day).join(', ') : allDays;
        csv += row([entry.name, entry.email, entry.persons, days, states[entry.status], time(entry.dateCreated)]);
    }
    return csv;
}

/** A name for the file: "anmeldungen-2030-05-04.csv" — the first day of the date. */
export const csvName = (prefix, event) => `${prefix}-${event.startDate}.csv`;

/** The place of each one on the waiting list (ticket #42), counted from 1 in the order they came — as the server moves them up: id → place. */
export function waitingPlaces(registrations, waiting) {
    const places = {};
    registrations.filter(entry => entry.status === waiting)
        .toSorted((a, b) => a.dateCreated.localeCompare(b.dateCreated) || a.id.localeCompare(b.id))
        .forEach((entry, index) => { places[entry.id] = index + 1; });
    return places;
}
