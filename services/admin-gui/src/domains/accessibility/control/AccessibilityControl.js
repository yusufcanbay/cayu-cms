import { get } from '../../../App.js';
import { get as apiGet, post as apiPost, put as apiPut } from '../../../shared/services/Action.js';

export { hintHref, statementDue } from './AccessibilityModel.js';

/*
 * Accessibility hints on the content (the server checks the page as the website shows it). Only hints — nothing is
 * refused because of them.
 */

/** The hints of one page in one view: [{ rule, blockId, field, text, values }]. */
export const loadPageHints = (pageId, view) =>
    apiGet(`/api/admin/accessibility/pages/${pageId}?view=${encodeURIComponent(view)}`).then(response => response.data);

/** Every page in every view switched on: [{ pageId, type, view, title, slug, hints }]. */
export const loadSiteHints = () => apiGet('/api/admin/accessibility').then(response => response.data);

/** A hint as people read it: what (title), why it matters, what is better. */
export function describeHint(hint) {
    const values = { text: hint.text, ...(hint.values ?? {}) };
    return {
        title: get(`accessibility.rules.${hint.rule}.title`, values),
        why: get(`accessibility.rules.${hint.rule}.why`, values),
        better: get(`accessibility.rules.${hint.rule}.better`, values),
    };
}


/** The words of the checks per language of the website: [{ language, vagueLinks, emptyAlts }], each { defaults, add, ignore }. */
export const loadWords = () => apiGet('/api/admin/accessibility/words').then(response => response.data);

/** Saves what the website adds and ignores in one language (admins). */
export const saveWords = (words) => apiPut('/api/admin/accessibility/words', words).then(response => response.data);

/** The word of a hint ("hier", "Bild") — only hints about a word of the lists have one. */
export const hintWord = (hint) => hint.values?.word ?? null;

/** "Do not report this word on this website any more", straight from a hint (everybody who writes). */
export function ignoreHintWord(hint, view) {
    const kind = hint.rule === 'altMeaningless' ? 'EMPTY_ALTS' : 'VAGUE_LINKS';
    const language = view.split('-')[0];
    return apiPost(`/api/admin/accessibility/words/${encodeURIComponent(language)}/ignore`, { kind, word: hintWord(hint) })
        .then(response => response.data);
}

/** The accessibility statement as saved (null: none yet) and the barriers found now: { statement, automatic }. */
export const loadStatement = () => apiGet('/api/admin/accessibility/statement').then(response => response.data);

/** Saves the statement and makes its page as a draft; resolves { statement, automatic }. */
export const saveStatement = (statement) => apiPut('/api/admin/accessibility/statement', statement).then(response => response.data);

/** The page in German Sign Language: { pageId } (null: none made yet). */
export const loadSignLanguage = () => apiGet('/api/admin/accessibility/sign-language').then(response => response.data);

/** Makes the page in German Sign Language from its template (or gives the one made before): { pageId }. */
export const makeSignLanguage = () => apiPost('/api/admin/accessibility/sign-language').then(response => response.data);

