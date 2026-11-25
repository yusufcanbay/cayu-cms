import store from '../../../store/Store.js';
import { saveDraft } from './EditorRequests.js';

/** How long after the last change the draft is saved (milliseconds): typing on does not send every letter. */
const AUTOSAVE_DELAY = 800;

let timer = null;

/** The draft saved now (one save after the other); resolves once it is saved or failed. */
export function saveNow() {
    clearTimeout(timer);
    return store.dispatch(saveDraft());
}

/** A change of the draft: into the store at once, saved a moment after the changes stop. */
export function edited(action) {
    store.dispatch(action);
    clearTimeout(timer);
    timer = setTimeout(saveNow, AUTOSAVE_DELAY);
}
