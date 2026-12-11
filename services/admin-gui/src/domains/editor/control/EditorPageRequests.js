import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { discardPage, loadMenu, loadPages, loadRevisions, publishPage, restoreRevision, saveMenu, savePageTemplate, unpublishPage }
    from '../../pages/control/PageControl.js';
import { forSaving, moveBranchBefore, placesAfterMove } from '../../menu/entity/MenuModel.js';
import { MENU } from '../../../shared/contracts.js';

// own file next to EditorRequests: the slice needs these for its extraReducers (one file would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err));
    }
});

/** The page put online (the views that are complete); its new state and version. */
export const publishDraft = request('editor/publish', (pageId) => publishPage(pageId));

/** A page taken off the website for a while (this one, or one below its menu entry) — it stays a draft. */
export const unpublishOne = request('editor/unpublish', (pageId) => unpublishPage(pageId));

/** The changes since publishing dropped: the draft is again what the website shows. */
export const discardChanges = request('editor/discard', (pageId) => discardPage(pageId));

/** The earlier states of the page, newest first. */
export const loadVersions = request('editor/versions', (pageId) => loadRevisions(pageId));

/** An earlier state back as the draft. */
export const restoreVersion = request('editor/restore', ({ pageId, revisionId }) => restoreRevision(pageId, revisionId));

/** The draft (saved first) as an own template for new pages. */
export const saveAsTemplate = request('editor/template', ({ name, pageId }) => savePageTemplate(name, pageId));

/** The entry of this page in a menu, edited beside it: the menu's entries, and the pages (new sub pages since the editor opened). */
export const openMenuEntry = request('editor/menuEntry', async ({ menu }) => {
    const [items] = await Promise.all([loadMenu(menu), loadPages()]);
    return { menu, items };
});

/** The menu with a change made in the panel, saved at once. */
export const saveMenuItems = request('editor/menuSave', async ({ menu, items }) => {
    await saveMenu(menu, forSaving(menu, items));
    return { menu, items };
});

/**
 * An entry of the main menu dragged or moved with its arrows in the page: saved; at: where it stands now (-1 when it
 * stayed where it was); places: the new place of every entry (index = old place), null when nothing moved.
 */
export const moveMainMenuEntry = request('editor/menuMove', async ({ from, before }) => {
    const items = structuredClone(await loadMenu(MENU.MAIN));
    const places = placesAfterMove(items, from, before);
    const at = moveBranchBefore(items, from, before);
    if (at >= 0) {
        await saveMenu(MENU.MAIN, forSaving(MENU.MAIN, items));
    }
    return { menu: MENU.MAIN, items, at, places };
});
