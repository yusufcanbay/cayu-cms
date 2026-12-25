import store from '../../../store/Store.js';
import { saveDraft } from './EditorRequests.js';
import { saveFooterDraft } from './FooterRequests.js';

/** How long after the last change the draft is saved (milliseconds): typing on does not send every letter. */
export const AUTOSAVE_DELAY = 800;

let timer = null;

/** Whether the page or the footer has changes not saved. */
export function hasUnsaved() {
    const { dirty, footerDirty } = store.getState().editor;
    return dirty || footerDirty;
}

/**
 * The draft saved now — the page's and the footer's (each one save after the other). Resolves once both are done: true when both are saved (or had
 * nothing to save), false when one failed — the error shows, and nothing may go on as if it were saved.
 */
export async function saveNow() {
    clearTimeout(timer);
    const results = await Promise.all([store.dispatch(saveDraft()), store.dispatch(saveFooterDraft())]);
    // nothing changed: the save did not even start (meta.condition)
    return results.every(result => !result.error || result.meta.condition);
}

/** A change of the draft: into the store at once, saved a moment after the changes stop. */
export function edited(action) {
    store.dispatch(action);
    clearTimeout(timer);
    timer = setTimeout(saveNow, AUTOSAVE_DELAY);
}
