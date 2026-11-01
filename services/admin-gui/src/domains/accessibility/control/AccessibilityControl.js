import { get } from '../../../App.js';
import { get as apiGet } from '../../../shared/services/Action.js';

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

/** Where the editor opens a hint: the page, in its view, with the block selected. */
export const hintHref = (pageId, view, blockId) =>
    `/admin/pages/${pageId}?view=${encodeURIComponent(view)}&block=${encodeURIComponent(blockId)}`;
