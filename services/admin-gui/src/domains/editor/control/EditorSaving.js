import store from '../../../store/Store.js';
import { saveDraft } from './EditorRequests.js';
import { saveFooterDraft } from './FooterRequests.js';

/** How long after the last change the draft is saved (milliseconds): typing on does not send every letter. */
export const AUTOSAVE_DELAY = 800;

let timer = null;

/** The draft saved now — the page's and the footer's (each one save after the other); resolves once both are saved or failed. */
export function saveNow() {
    clearTimeout(timer);
    return Promise.all([store.dispatch(saveDraft()), store.dispatch(saveFooterDraft())]);
}

/** A change of the draft: into the store at once, saved a moment after the changes stop. */
export function edited(action) {
    store.dispatch(action);
    clearTimeout(timer);
    timer = setTimeout(saveNow, AUTOSAVE_DELAY);
}
