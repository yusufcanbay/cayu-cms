import store from '../../../store/Store.js';
import { saveNow } from '../control/EditorSaving.js';

/*
 * The editor open now (EditorPage), for its parts in other files: the preview in the iframe (frameEditor) and drawing
 * it anew. Only one editor is open at a time.
 */

let host = null;

export const registerEditor = (editor) => {
    host = editor;
};

export const unregisterEditor = (editor) => {
    if (host === editor) {
        host = null;
    }
};

/** The editable preview (null while an earlier version is shown or nothing is open). */
export const frameEditor = () => host?.frameEditor ?? null;

/** An element of the editor (e.g. the heading of its panel). */
export const inEditor = (selector) => host?.querySelector(selector) ?? null;

/** The preview drawn anew (after a change of its structure). */
export const refreshPreview = () => host?.refreshPreview() ?? Promise.resolve();

/** The draft saved now and, if that worked, the preview drawn anew. */
export async function saveAndRefresh() {
    await saveNow();
    if (store.getState().editor.status !== 'error') {
        await refreshPreview();
    }
}
