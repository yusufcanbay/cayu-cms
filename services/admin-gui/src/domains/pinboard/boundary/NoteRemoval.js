import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { siteViews } from '../../../shared/utils/views.js';
import { removeNote } from '../control/PinboardRequests.js';
import { titleOf } from '../entity/PinboardModel.js';

/** A note deleted after asking — in the list of the notes and right in the pinboard of a page. Resolves the action of removeNote, null when cancelled. */
export async function removeNoteAsked(note) {
    const title = titleOf(note, siteViews(store.getState().site.site)[0]);
    if (!await confirmDialog({ title: get('pinboard.removeTitle'), text: get('pinboard.removeText', { title }), confirmLabel: get('pinboard.remove'), danger: true })) {
        return null;
    }
    return store.dispatch(removeNote({ id: note.id, title }));
}
