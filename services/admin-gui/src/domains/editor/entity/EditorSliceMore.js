import { SAVE_OF, isOpen, refusal, saveSucceeded } from './EditorDraft.js';
import { loadHints } from '../control/EditorRequests.js';
import { footerPublished, footerSaved } from '../control/FooterRequests.js';
import { discardChanges, loadVersions, moveMainMenuEntry, openMenuEntry, publishDraft, restoreVersion, saveAsTemplate, saveMenuItems, unpublishOne }
    from '../control/EditorPageRequests.js';

/** What publishing or taking offline changes of the draft: the texts typed meanwhile stay. */
const STATE_FIELDS = ['status', 'views', 'unpublishedChanges', 'version'];

const failed = (state, { payload }) => {
    Object.assign(state, { error: payload, message: null });
};

/** The draft is another one now: an earlier version restored, or the page as it is online. */
const draftReplaced = (state, { payload: page }) => {
    if (isOpen(state, page.id)) {
        Object.assign(state, { page, viewing: null, dirty: false, status: 'saved', error: null });
    }
};

/** The entry of this page in the menu: the panel shows it while there is one (removed: the panel closes). */
function menuShown(state, menu, items) {
    // another page is opening: its panel is still closed
    if (!state.page) {
        return;
    }
    const entryIndex = items.findIndex(item => item.pageId === state.page.id);
    if (entryIndex < 0) {
        Object.assign(state, { menuEdit: null, panel: state.panel === 'menu' ? null : state.panel });
        return;
    }
    state.menuEdit = { menu, items, entryIndex };
}

/** The requests of the editor about the page as a whole (EditorPageRequests.js), the hints. */
export function editorExtraReducers(builder) {
    builder
        .addCase(loadHints.fulfilled, (state, { payload: { pageId, view, hints } }) => {
            if (isOpen(state, pageId) && view === state.view) {
                state.hints = hints;
            }
        })
        .addCase(publishDraft.fulfilled, (state, { payload: published }) => {
            if (isOpen(state, published.id)) {
                STATE_FIELDS.forEach(field => {
                    state.page[field] = published[field];
                });
            }
        })
        .addCase(publishDraft.rejected, failed)
        .addCase(unpublishOne.fulfilled, (state, { payload: unpublished }) => {
            if (isOpen(state, unpublished.id)) {
                STATE_FIELDS.forEach(field => {
                    state.page[field] = unpublished[field];
                });
            }
        })
        .addCase(unpublishOne.rejected, failed)
        .addCase(loadVersions.fulfilled, (state, { payload: revisions, meta }) => {
            if (isOpen(state, meta.arg)) {
                state.revisions = revisions;
            }
        })
        .addCase(loadVersions.rejected, failed)
        .addCase(restoreVersion.fulfilled, draftReplaced)
        .addCase(restoreVersion.rejected, failed)
        .addCase(discardChanges.fulfilled, draftReplaced)
        .addCase(discardChanges.rejected, failed)
        .addCase(saveAsTemplate.rejected, failed)
        .addCase(openMenuEntry.fulfilled, (state, { payload: { menu, items } }) => menuShown(state, menu, items))
        .addCase(openMenuEntry.rejected, failed)
        .addCase(saveMenuItems.fulfilled, (state, { payload: { menu, items } }) => menuShown(state, menu, items))
        .addCase(saveMenuItems.rejected, failed)
        .addCase(moveMainMenuEntry.fulfilled, (state, { payload: { menu, items } }) => {
            if (state.menuEdit?.menu === menu) {
                menuShown(state, menu, items);
            }
        })
        .addCase(moveMainMenuEntry.rejected, failed)
        // the footer as it is now goes to the server: changes meanwhile make it unsaved again
        .addCase(footerSaved.pending, (state) => {
            state.footerDirty = false;
        })
        // no footer: another page is opening, it comes with the footer as saved here
        .addCase(footerSaved.fulfilled, (state, { payload: saved }) => {
            if (state.footer) {
                state.footer.changed = Boolean(saved.changed);
                saveSucceeded(state, SAVE_OF.FOOTER);
            }
        })
        .addCase(footerSaved.rejected, (state, { payload }) => {
            if (state.footer) {
                Object.assign(state, { footerDirty: true, status: 'error', error: { ...payload, fromSave: SAVE_OF.FOOTER } });
            } else {
                // left already: its changes are lost — said on the page open now
                state.error = refusal('editor.leftFooterNotSaved');
            }
        })
        .addCase(footerPublished.fulfilled, (state, { payload: published }) => {
            if (state.footer) {
                state.footer.changed = Boolean(published.changed);
            }
        })
        .addCase(footerPublished.rejected, failed);
}
