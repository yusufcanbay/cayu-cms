import { loadAi, loadHints } from '../control/EditorRequests.js';
import { footerPublished, footerSaved } from '../control/FooterRequests.js';
import { discardChanges, loadVersions, moveMainMenuEntry, openMenuEntry, publishDraft, restoreVersion, saveAsTemplate, saveMenuItems, unpublishOne }
    from '../control/EditorPageRequests.js';

/** What publishing or taking offline changes of the draft: the texts typed meanwhile stay. */
const STATE_FIELDS = ['status', 'views', 'unpublishedChanges', 'version'];

const failed = (state, { payload }) => {
    Object.assign(state, { error: payload, message: null });
};

/** The entry of this page in the menu: the panel shows it while there is one (removed: the panel closes). */
function menuShown(state, menu, items) {
    const entryIndex = items.findIndex(item => item.pageId === state.page.id);
    if (entryIndex < 0) {
        Object.assign(state, { menuEdit: null, panel: state.panel === 'menu' ? null : state.panel });
        return;
    }
    state.menuEdit = { menu, items, entryIndex };
}

/** The requests of the editor about the page as a whole (EditorPageRequests.js), the hints and the AI check. */
export function editorExtraReducers(builder) {
    builder
        .addCase(loadAi.fulfilled, (state, { payload: ai }) => {
            state.ai = ai;
        })
        .addCase(loadHints.fulfilled, (state, { payload: { view, hints } }) => {
            if (view === state.view) {
                state.hints = hints;
            }
        })
        .addCase(publishDraft.fulfilled, (state, { payload: published }) => {
            STATE_FIELDS.forEach(field => {
                state.page[field] = published[field];
            });
        })
        .addCase(publishDraft.rejected, failed)
        .addCase(unpublishOne.fulfilled, (state, { payload: unpublished }) => {
            if (unpublished.id === state.page.id) {
                STATE_FIELDS.forEach(field => {
                    state.page[field] = unpublished[field];
                });
            }
        })
        .addCase(unpublishOne.rejected, failed)
        .addCase(loadVersions.fulfilled, (state, { payload: revisions }) => {
            state.revisions = revisions;
        })
        .addCase(loadVersions.rejected, failed)
        .addCase(restoreVersion.fulfilled, (state, { payload: restored }) => {
            Object.assign(state, { page: restored, viewing: null, dirty: false, status: 'saved', error: null });
        })
        .addCase(restoreVersion.rejected, failed)
        .addCase(discardChanges.fulfilled, (state, { payload: online }) => {
            Object.assign(state, { page: online, viewing: null, dirty: false, status: 'saved', error: null });
        })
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
        .addCase(footerSaved.fulfilled, (state, { payload: saved }) => {
            state.footer.changed = Boolean(saved.changed);
            Object.assign(state, { status: state.dirty || state.footerDirty ? 'unsaved' : 'saved', savedAt: state.savedAt + 1 });
        })
        .addCase(footerSaved.rejected, (state, { payload }) => {
            Object.assign(state, { footerDirty: true, status: 'error', error: { ...payload, fromSave: true } });
        })
        .addCase(footerPublished.fulfilled, (state, { payload: published }) => {
            state.footer.changed = Boolean(published.changed);
        })
        .addCase(footerPublished.rejected, failed);
}
