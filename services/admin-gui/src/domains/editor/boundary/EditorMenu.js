import { Router } from '../../../libs/vaadin-router.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { isEasy } from '../../../shared/utils/views.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';
import { newPageDialog } from '../../pages/boundary/NewPageDialog.js';
import { moveMainMenuEntry, openMenuEntry as loadMenuEntry, saveMenuItems } from '../control/EditorPageRequests.js';
import { saveNow } from '../control/EditorSaving.js';
import { editorSaid, menuEntryChanged, panelOpened } from '../entity/EditorSlice.js';
import { frameEditor, inEditor, refreshPreview } from './EditorHost.js';

/*
 * The entry of the open page in a menu, edited beside it (cayu-editor-menu-panel), and what the menus in the preview do:
 * the label typed in place, entries dragged, "+ Seite".
 */

/** How long after typing the label of a menu entry stops it is saved (milliseconds). */
const LABEL_DELAY = 600;

let labelTimer = null;

const editor = () => store.getState().editor;

/** The entry of this page in a menu, beside the page; focus: the keyboard goes to the panel (not when typing in the menu). */
export async function openMenuEntry(menu, focus) {
    if (!focus && editor().panel === 'menu' && editor().menuEdit?.menu === menu) {
        return;
    }
    const loaded = await store.dispatch(loadMenuEntry({ menu }));
    if (loaded.error || !editor().menuEdit) {
        return;
    }
    store.dispatch(panelOpened({ panel: 'menu' }));
    // an earlier version that was shown makes way for the draft
    if (frameEditor() === null) {
        await refreshPreview();
    }
    if (focus) {
        requestAnimationFrame(() => focusInAdmin(inEditor('.cayu-editor__panel h2')));
    }
}

/** A change of the menu in the panel (see MenuEdit.js), saved at once; the preview shows the result. */
export async function changeMenu(change) {
    store.dispatch(menuEntryChanged(change));
    const { menu, items } = editor().menuEdit;
    const saved = await store.dispatch(saveMenuItems({ menu, items }));
    if (saved.error) {
        // the menu as it is on the server again
        await store.dispatch(loadMenuEntry({ menu }));
        return;
    }
    await refreshPreview();
}

/** The label of this page's menu entry typed in the menu: saved a moment after typing stops, for the view shown. */
export function menuLabelTyped(menu, text) {
    clearTimeout(labelTimer);
    labelTimer = setTimeout(async () => {
        if (editor().menuEdit?.menu !== menu) {
            await openMenuEntry(menu, false);
        }
        const edit = editor().menuEdit;
        if (!edit) {
            return;
        }
        store.dispatch(menuEntryChanged({ kind: 'label', index: edit.entryIndex, view: editor().view, text }));
        await store.dispatch(saveMenuItems({ menu, items: editor().menuEdit.items }));
    }, LABEL_DELAY);
}

/** An existing page as the last sub entry of this page's entry; its labels are the page's titles. */
export function addSubEntry(pageId) {
    const page = store.getState().pages.list.find(candidate => candidate.id === pageId);
    const labels = Object.fromEntries(Object.entries(page.translations)
        .filter(([view]) => !isEasy(view)).map(([view, translation]) => [view, translation.title]));
    return changeMenu({ kind: 'add', entry: { labels, pageId, url: null }, parentIndex: editor().menuEdit.entryIndex });
}

/**
 * An entry of the main menu (a main entry, or a tab among its siblings) dragged or moved with its arrows in the page:
 * saved, the preview renewed — the keyboard stays on the arrow; an open menu panel shows the new order.
 */
export function moveMenuEntry(move) {
    // one after another: a move asks for the places only once the one before has numbered the preview anew
    moving = moving.then(() => movedEntry(move));
    return moving;
}

let moving = Promise.resolve();

async function movedEntry({ entry, before, step }) {
    const shown = entry.ownerDocument;
    const from = Number(entry.dataset.cayuMenuEntry);
    const to = before ? Number(before.dataset.cayuMenuEntry) : null;
    const moved = await store.dispatch(moveMainMenuEntry({ from, before: to }));
    if (moved.error || moved.payload.at < 0) {
        // the preview showed a move that did not happen
        await refreshPreview();
        return;
    }
    // only the preview the move was made in: one drawn meanwhile has the new places already
    if (frameEditor()?.doc === shown) {
        frameEditor().renumberMenu(moved.payload.places);
    }
    await refreshPreview();
    if (step) {
        frameEditor()?.focusMenuMove(moved.payload.at, step);
    }
}

/** "+ Seite" at the end of the main menu: a new page, an entry of the menu right away — and open to be filled in. */
export async function newMenuPage() {
    const created = await newPageDialog({ language: store.getState().site.site.defaultLanguage });
    if (created) {
        await saveNow();
        Router.go(`/admin/pages/${created.id}`);
    }
}

/** A new page below this page's entry (the dialog adds it to the menu); this page stays open. */
export async function newSubPage() {
    const { menu, entryIndex } = editor().menuEdit;
    const language = store.getState().site.site.defaultLanguage;
    const created = await newPageDialog({ language, menuParent: entryIndex });
    if (created) {
        store.dispatch(editorSaid({ key: 'pages.new.done', values: { title: created.translations[language]?.title ?? '' } }));
        await openMenuEntry(menu, true);
        await refreshPreview();
    }
}

/** The whole menu under "Menü" (this page saved first). */
export async function wholeMenu() {
    await saveNow();
    Router.go('/admin/menu');
}

/** The label of an entry in the view shown, else the default language, else any. */
export function entryName(entry) {
    const view = editor().view;
    const { site } = store.getState().site;
    return entry.labels[view] || entry.labels[site.defaultLanguage] || Object.values(entry.labels)[0] || '';
}

/** The words of a message about a page (e.g. "… ist nicht mehr online"). */
export const pageSaid = (key, page) => editorSaid({ key, values: { title: page.translations[store.getState().site.site.defaultLanguage]?.title ?? '' } });

/** The heading of the menu panel. */
export const menuTitle = (entry) => get('editor.menuEntry.title', { name: entryName(entry) });
