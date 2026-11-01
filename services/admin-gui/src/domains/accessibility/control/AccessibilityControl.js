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


/** The accessibility statement as saved (null: none yet) and the barriers found now: { statement, automatic }. */
export const loadStatement = () => apiGet('/api/admin/accessibility/statement').then(response => response.data);

/** Saves the statement and makes its page as a draft; resolves { statement, automatic }. */
export const saveStatement = (statement) => apiPut('/api/admin/accessibility/statement', statement).then(response => response.data);

/** The page in German Sign Language: { pageId } (null: none made yet). */
export const loadSignLanguage = () => apiGet('/api/admin/accessibility/sign-language').then(response => response.data);

/** Makes the page in German Sign Language from its template (or gives the one made before): { pageId }. */
export const makeSignLanguage = () => apiPost('/api/admin/accessibility/sign-language').then(response => response.data);

