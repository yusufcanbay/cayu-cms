import { STATEMENT_STATUS, WORD_KIND } from '../../../shared/contracts.js';

/* Accessibility without the browser: where a hint leads, when the statement is due, the drafts of the cards — tested on their own. */

/** The statement is checked once a year: the warning comes this long after the last check, a month before, so there is time. */
const MONTHS_UNTIL_DUE = 11;

/** Where the editor opens a hint: the page, in its view, with the block selected. */
export const hintHref = (pageId, view, blockId) =>
    `/admin/pages/${pageId}?view=${encodeURIComponent(view)}&block=${encodeURIComponent(blockId)}`;

/** The yearly check is due: the last one is more than eleven months ago. */
export function statementDue(reviewed, today = new Date()) {
    if (!reviewed) {
        return false;
    }
    const due = new Date(reviewed);
    due.setMonth(due.getMonth() + MONTHS_UNTIL_DUE);
    return today >= due;
}


/** The pages with hints, and how many hints they have together. */
export function withHints(pages) {
    const found = pages.filter(page => page.hints.length > 0);
    return { pages: found, hints: found.reduce((sum, page) => sum + page.hints.length, 0) };
}

/** The word of a hint ("hier", "Bild") — only hints about a word of the lists have one. */
export const hintWord = (hint) => hint.values?.word ?? null;

/** The lists as the server names them when a word is ignored (core: WordKind — the enum's names, not the JSON keys of WORD_KIND). */
const IGNORE_EMPTY_ALTS = 'EMPTY_ALTS';
const IGNORE_VAGUE_LINKS = 'VAGUE_LINKS';

/** Which list a hint's word belongs to: words for meaningless alt texts, else words for vague links. */
export function ignoreKind(hint) {
    if (hint.rule === 'altMeaningless') {
        return IGNORE_EMPTY_ALTS;
    }
    return IGNORE_VAGUE_LINKS;
}

/** The language of a view: "de-x-easy" → "de". */
export const languageOfView = (view) => view.split('-')[0];

/** Lines of a text field → words (empty lines left out). */
export const lines = (text) => text.split('\n').map(line => line.trim()).filter(line => line.length > 0);

/** The words of one language as typed: per kind the two text fields (add, ignore), one word per line. */
export function wordsDraft(words) {
    const draft = {};
    Object.values(WORD_KIND).forEach(kind => { draft[kind] = { add: words[kind].add.join('\n'), ignore: words[kind].ignore.join('\n') }; });
    return draft;
}

/**
 * The draft of one language after the server added a word to its lists (before, after: the words as saved): a text field nobody typed in is as
 * saved, one with something typed keeps it and gets what is new.
 */
export function draftWithNewWords(draft, before, after) {
    const [old, fresh] = [wordsDraft(before), wordsDraft(after)];
    const merged = (kind, part) => {
        const typed = draft[kind][part];
        if (typed === old[kind][part]) {
            return fresh[kind][part];
        }
        const added = after[kind][part].filter(word => !before[kind][part].includes(word) && !lines(typed).includes(word));
        return added.length ? [...lines(typed), ...added].join('\n') : typed;
    };
    return Object.fromEntries(Object.values(WORD_KIND).map(kind => [kind, { add: merged(kind, 'add'), ignore: merged(kind, 'ignore') }]));
}

/** What goes to the server for one language: the words of each text field. */
export function wordsToSave(language, draft) {
    const words = { language };
    Object.values(WORD_KIND).forEach(kind => { words[kind] = { add: lines(draft[kind].add), ignore: lines(draft[kind].ignore) }; });
    return words;
}

/** A statement to start with: the website's name as the organisation, partly accessible, nothing else yet. */
export function statementDraft(statement, siteName) {
    const start = statement ?? { organisation: siteName, status: STATEMENT_STATUS.PARTIAL, contactName: '', phone: '', email: '', barriers: [] };
    return { ...start, barriers: [...(start.barriers ?? [])] };
}

/** A further barrier the person adds, every field empty. */
export const emptyBarrier = () => ({ title: '', description: '', measure: '', schedule: '', alternative: '' });

/** "Fully accessible" is not offered while barriers are known — found by CaYu or written by the person. */
export const fullBlocked = (automatic, barriers) => automatic.length + barriers.length > 0;

/**
 * The hints of a page by view without those of a word marked "not on this website" — from every view of its
 * language at once (the word is ignored per language).
 */
export function withoutWord(groups, hint, view) {
    const language = languageOfView(view);
    return groups.map(group => (languageOfView(group.view) === language
        ? { ...group, hints: group.hints.filter(other => other.rule !== hint.rule || hintWord(other) !== hintWord(hint)) }
        : group));
}
