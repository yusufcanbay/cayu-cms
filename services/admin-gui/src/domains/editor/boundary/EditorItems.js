import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { baseLanguage, isEasy, pageTitle, publicPath } from '../../../shared/utils/views.js';
import { hintSentence } from '../../accessibility/boundary/HintList.js';
import { BLOCK_SHOW } from '../../../shared/contracts.js';
import { createAddressFor, refreshAddresses, removeAddress, saveAddressField } from '../control/EditorRequests.js';
import { edited } from '../control/EditorSaving.js';
import { blockOf, entryIsEmpty, postsOf, refusal } from '../entity/EditorDraft.js';
import { blockNotices } from '../entity/EditorModel.js';
import { addressShown, blockListChanged, blockShowChosen, blockValueChanged, editorRefused, entryRestored } from '../entity/EditorSlice.js';
import { itemFields } from './BlockPanel.js';
import { itemDialog } from './ItemDialog.js';
import { chooseImage, linkTarget, newPost } from './EditorActions.js';
import { frameEditor, refreshPreview, saveAndRefresh } from './EditorHost.js';

/*
 * What the controls of a block need (side panel, dialog of a list entry) — built anew from the store each time they
 * are drawn — and what they do: list entries, addresses, the notes on a block.
 */

const editor = () => store.getState().editor;

/** "DE", "DE Leicht", "EN": how a view is named in the editor. */
export function viewLabel(view) {
    const language = baseLanguage(view).toUpperCase();
    return isEasy(view) ? `${language} ${get('views.easy')}` : language;
}

/** Notes on the blocks in this view, with their texts: worked out here, and the accessibility hints of the server. */
export function notices() {
    const { page, schemas, view, hints, media } = editor();
    const local = page.content.blocks.flatMap(block => blockNotices(block, schemas[block.type], view, media)
        .map(key => ({ blockId: block.id, text: get(`editor.notice.${key}`, { view: viewLabel(view) }) })));
    const checked = hints.map(hint => ({ blockId: hint.blockId, text: hintSentence(hint) }));
    return [...local, ...checked];
}

/** The marks of the preview (what is typed in the page itself), for the controls: they leave that out. */
function marks(blockId) {
    const doc = frameEditor()?.doc;
    const inside = (selector) => [...(doc?.querySelectorAll(`[data-cayu-block="${blockId}"] ${selector}`) ?? [])];
    const inlinePaths = new Set(inside(':is([data-cayu-field], [data-cayu-rating], [data-cayu-link])')
        .flatMap(element => [element.dataset.cayuField, element.dataset.cayuRating, element.dataset.cayuLink].filter(Boolean)));
    const itemLists = new Set(inside(':is([data-cayu-item-add], [data-cayu-entry-add])').map(element => element.dataset.cayuItemAdd ?? element.dataset.cayuEntryAdd));
    const entryLists = new Set(inside('[data-cayu-entry-add]').map(element => element.dataset.cayuEntryAdd));
    return { inlinePaths, itemLists, entryLists };
}

/**
 * What the controls of a block need (see BlockPanel.js): its schema and view, what is edited in the page itself, the
 * media, forms, icons and posts to choose from. onChange: after a change went into the store (the panel draws anew).
 * live: each change saved at once and shown in the preview (the side panel); else saved later (the dialog of an entry).
 */
export function blockContext(blockId, onChange, live = true) {
    const { page, footer, schemas, view, forms, media, icons, addresses } = editor();
    const { site, homePageId } = store.getState().site;
    const pages = store.getState().pages.list;
    const block = blockOf(page, blockId, footer);
    const changed = (action) => {
        if (live) {
            store.dispatch(action);
            saveAndRefresh().then(onChange);
        } else {
            edited(action);
        }
        onChange();
    };
    return {
        block, schema: schemas[block.type], view, ...marks(blockId), forms, media, icons, pages, addresses,
        posts: postsOf(pages),
        eventCategories: store.getState().events.categories,
        language: site.defaultLanguage,
        pathOf: (linked) => publicPath(linked, site.defaultLanguage, homePageId),
        notices: notices().filter(notice => notice.blockId === blockId).map(notice => notice.text),
        easyEnabled: (site.easyLanguages ?? []).length > 0,
        onValue: (path, value, options) => changed(blockValueChanged({ blockId, path, value, options })),
        onList: (list, change, index) => changed(blockListChanged({ blockId, list, change, index })),
        onShow: (show) => changed(blockShowChosen({ blockId, show, all: BLOCK_SHOW.ALL })),
        onChooseImage: (path) => chooseImage(blockId, path),
        onChooseLink: (current, removable) => linkTarget(current, removable),
        onNewPost: () => newPost(blockId),
        onAddressChange: (address, field, value) => changeAddressOf(address, field, value),
        onAddressNew: () => newAddress(blockId),
        onAddressDelete: (address) => deleteAddress(blockId, address),
    };
}

/**
 * A list entry clicked in the page (or just added): its fields in a dialog, saved when it closes; "Remove" — or
 * leaving a new one empty — removes it, "Cancel" puts it back as it was (a new one goes again).
 */
export async function editItem(blockId, list, index, added) {
    // as it was before the dialog: "Cancel" puts it back
    const before = structuredClone(blockOf(editor().page, blockId, editor().footer).data[list][index]);
    const result = await itemDialog({
        title: get(`editor.item.title.${list}`),
        renderFields: (draw) => itemFields(blockContext(blockId, draw, false), list, index),
    });
    const entry = blockOf(editor().page, blockId, editor().footer).data[list][index];
    if (result === 'removed' || (added && (result === 'cancelled' || entryIsEmpty(entry)))) {
        edited(blockListChanged({ blockId, list, change: 'remove', index }));
    } else if (result === 'cancelled') {
        edited(entryRestored({ blockId, list, index, entry: before }));
    }
    await saveAndRefresh();
}

/** A field of an address typed in the side panel: saved for the whole website — every page that shows it has it at once. */
async function changeAddressOf(address, field, value) {
    const saved = await store.dispatch(saveAddressField({ addressId: address.id, field, value }));
    if (!saved.error) {
        await store.dispatch(refreshAddresses());
        await refreshPreview();
    }
}

/** "+ New address": an empty one, shown by this contact box — the cursor goes into its name. */
async function newAddress(blockId) {
    const created = await store.dispatch(createAddressFor());
    if (created.error) {
        return;
    }
    store.dispatch(addressShown({ blockId, addressId: created.payload.main ? null : created.payload.id }));
    await store.dispatch(refreshAddresses());
    await saveAndRefresh();
    requestAnimationFrame(() => document.querySelector(`#cayu-field-${blockId}-address-name`)?.focus());
}

/**
 * Deletes an address this contact box shows — only if no other page shows it; this box shows the main address then.
 * If the website still shows it somewhere (also in what is online), it stays and the box keeps it.
 */
async function deleteAddress(blockId, address) {
    const { page } = editor();
    const { site } = store.getState().site;
    const others = (address.pages ?? []).filter(pageId => pageId !== page.id)
        .map(pageId => store.getState().pages.list.find(other => other.id === pageId))
        .filter(Boolean)
        .map(other => pageTitle(other, site.defaultLanguage));
    if (others.length) {
        store.dispatch(editorRefused(refusal('editor.address.stillShown', { pages: others.join(', ') })));
        return;
    }
    if (!await confirmDialog({ title: get('editor.address.deleteTitle'), text: get('editor.address.deleteText', { name: address.name ?? '' }),
        confirmLabel: get('editor.address.delete'), danger: true })) {
        return;
    }
    const before = blockOf(page, blockId, editor().footer).data?.address ?? null;
    store.dispatch(addressShown({ blockId, addressId: null }));
    await saveAndRefresh();
    const removed = await store.dispatch(removeAddress(address.id));
    if (removed.error) {
        // still shown somewhere: the box keeps it
        store.dispatch(addressShown({ blockId, addressId: before }));
        await saveAndRefresh();
        store.dispatch(editorRefused(removed.payload));
        return;
    }
    await store.dispatch(refreshAddresses());
    await refreshPreview();
}
