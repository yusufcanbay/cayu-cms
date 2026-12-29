import { PINBOARD_NOTE_STATUS } from '../../../shared/contracts.js';
import { todayOf } from '../../events/entity/EventModel.js';

/** How long a note hangs unless another last day is chosen: four weeks. */
export const DAYS_SHOWN = 28;

const emptyTexts = (views) => Object.fromEntries(views.map(view => [view, { title: '', text: '' }]));

/** The last day suggested for a note put up today (YYYY-MM-DD). */
export const suggestedUntil = (now) => todayOf(new Date(now.getFullYear(), now.getMonth(), now.getDate() + DAYS_SHOWN));

/** A new note: up for four weeks, not online before somebody says so. */
export function emptyDraft(views, now) {
    return { id: null, visibleUntil: suggestedUntil(now), texts: emptyTexts(views), imageId: null, link: null, status: PINBOARD_NOTE_STATUS.DRAFT };
}

/** A note of the server as a draft of the dialog; one that is over gets a new last day — it is opened to be put up again. */
export function draftOf(note, views, now) {
    const texts = emptyTexts(views);
    for (const [view, { title, text }] of Object.entries(note.texts)) {
        texts[view] = { title, text };
    }
    const visibleUntil = isOver(note, todayOf(now)) ? suggestedUntil(now) : note.visibleUntil;
    return { id: note.id, visibleUntil, texts, imageId: note.imageId ?? null, link: note.link ?? null, status: note.status };
}

/** What the server gets: a language view where nothing was typed is left out; one with only a title or only a text goes along, the server asks for the rest. */
export function toRequest(draft) {
    const texts = {};
    for (const [view, { title, text }] of Object.entries(draft.texts)) {
        if (title.trim() || text.trim()) {
            texts[view] = { title: title.trim(), text: text.trim() };
        }
    }
    return { visibleUntil: draft.visibleUntil, texts, imageId: draft.imageId, link: draft.link, status: draft.status };
}

/** Title and text of a view belong together: both are needed in the first view, and in the others as soon as one of them is typed. */
export function textsRequired(draft, view) {
    const { title, text } = draft.texts[view];
    return view === Object.keys(draft.texts)[0] || Boolean(title.trim() || text.trim());
}

/** The title in this view, else in the first view the note has. */
export const titleOf = (note, view) => (note.texts[view] ?? Object.values(note.texts)[0])?.title ?? '';

/** Over: the last day is before today (both YYYY-MM-DD — compared as text, that is their order); on the day itself it still hangs. */
export const isOver = (note, today) => note.visibleUntil < today;

/** The notes that hang (or will, as drafts), then those over — both the newest first, as the server sends them. */
export function splitByToday(notes, today) {
    return { current: notes.filter(note => !isOver(note, today)), over: notes.filter(note => isOver(note, today)) };
}

/** "26. Januar 2027": the last day as the browser writes dates in this language. */
export function dayLabel(day, locale) {
    return new Intl.DateTimeFormat(locale, { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(`${day}T00:00:00Z`));
}
