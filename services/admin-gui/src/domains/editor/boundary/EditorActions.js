import { loadEvents } from '../../events/control/EventsRequests.js';
import { todayOf } from '../../events/entity/EventModel.js';
import { choosableCategories, draftChanged, eventDialogOpened } from '../../events/entity/EventsSlice.js';
import { siteViews } from '../../../shared/utils/views.js';
import { Router } from '../../../libs/vaadin-router.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { iconDialog } from '../../../shared/components/IconDialog.js';
import { linkTargetDialog, richTextLinkDialog } from '../../../shared/components/LinkTargetDialog.js';
import { baseLanguage } from '../../../shared/utils/views.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import { LOGO_KIND } from '../../media/entity/MediaFiles.js';
import { siteLinks } from '../../pages/control/SiteLinks.js';
import { loadNotes } from '../../pinboard/control/PinboardRequests.js';
import { removeNoteAsked } from '../../pinboard/boundary/NoteRemoval.js';
import { noteDialogOpened } from '../../pinboard/entity/PinboardSlice.js';
import { newPageDialog } from '../../pages/boundary/NewPageDialog.js';
import { COMPONENT_PLACE, MEDIA_KIND, PAGE_TYPE } from '../../../shared/contracts.js';
import { chooseLogo, loadEditorMedia, makeMap } from '../control/EditorRequests.js';
import { edited, saveNow } from '../control/EditorSaving.js';
import { blockOf, entryIsEmpty, entryPath, refusal, requiredPicture } from '../entity/EditorDraft.js';
import { fieldSchema, readValue } from '../entity/EditorModel.js';
import { blockDropped, blockInserted, blockListChanged, blockMoved, blockOptionDragged, blockRemoved, blockValueChanged, editorRefused, entryAdded,
    mapCreated, mediaChosen, panelOpened, postCreatedFor } from '../entity/EditorSlice.js';
import { addBlockDialog } from './AddBlockDialog.js';
import { FOOTER_GROUPS } from '../control/ComponentGroups.js';
import { holderOf, schemasOf } from '../entity/FooterEdit.js';
import { componentName } from '../entity/ComponentName.js';
import { editItem } from './EditorItems.js';
import { moveMenuEntry, newMenuPage, openMenuEntry } from './EditorMenu.js';
import { frameEditor, inEditor, refreshPreview, saveAndRefresh } from './EditorHost.js';

/*
 * What a click in the preview does (FrameEditor's onAction and its other callbacks): choose an image, icon or link,
 * add, move and remove components and entries, open a menu entry or another page. Each change goes into the draft in
 * the store (EditorSlice.js).
 */

const editor = () => store.getState().editor;

/** A link in formatted text: the same dialog as for buttons, in the language of the text. */
export const richTextLink = (current) => richTextLinkDialog({ current, ...siteLinks(), viewLanguage: baseLanguage(editor().view) });

/** The dialog for a link target: the value to store, '' when removed, null when cancelled. */
export function linkTarget(current, removable) {
    // phone and mail may be the website's own (of its main address): the button follows when they change
    const main = editor().addresses.find(address => address.main);
    return linkTargetDialog({ current, removable, ...siteLinks(), website: { phone: main?.phone ?? null, email: main?.email ?? null } });
}

/** The logo clicked in the header (or "+ Logo"): another image from the media, for the whole website. */
async function chooseLogoImage() {
    const mediaId = await pickMedia({ language: store.getState().site.site.defaultLanguage, kind: LOGO_KIND });
    if (mediaId) {
        const chosen = await store.dispatch(chooseLogo(mediaId));
        if (!chosen.error) {
            await refreshPreview();
        }
    }
}

/** A change chosen in a dialog: saved at once, the preview shows it. */
async function chosen(action) {
    store.dispatch(action);
    await saveAndRefresh();
}

/** Opens the chooser for the field's kind of media (image, video, subtitles); a map is made from the address. */
export async function chooseImage(blockId, path) {
    const block = blockOf(editor().page, blockId, editor().footer);
    const kind = fieldSchema(editor().schemas[block.type], path)?.accept ?? MEDIA_KIND.IMAGE;
    if (kind === MEDIA_KIND.MAP) {
        await createMap(block, path);
        return;
    }
    const mediaId = await pickMedia({ language: store.getState().site.site.defaultLanguage, kind });
    if (mediaId) {
        // names of newly uploaded media for the side panel
        await store.dispatch(loadEditorMedia());
        await chosen(mediaChosen({ blockId, path, mediaId }));
    }
}

/** Asks the server for a map picture of the block's address — the only moment anything is loaded from OpenStreetMap. */
async function createMap(block, path) {
    const address = block.data?.address?.trim();
    if (!address) {
        store.dispatch(editorRefused(refusal('errors.map.addressMissing')));
        return;
    }
    const made = await store.dispatch(makeMap({ address, view: editor().view }));
    if (!made.error) {
        const { mediaId, lat, lon } = made.payload;
        await store.dispatch(loadEditorMedia());
        await chosen(mapCreated({ blockId: block.id, path, mediaId, lat, lon, address }));
    }
}

/** An icon clicked in the page: the choice of icons, the chosen one (or none) saved at once. */
async function chooseIcon(block, path) {
    const current = readValue(block, editor().schemas[block.type], path, editor().view);
    const name = await iconDialog({ set: editor().icons, current });
    if (name !== null) {
        await chosen(blockValueChanged({ blockId: block.id, path, value: name || null }));
    }
}

/** Where a link leads: a page of the website or an address, chosen in a dialog. */
async function chooseLink(block, path) {
    const schema = editor().schemas[block.type];
    const value = await linkTarget(readValue(block, schema, path, editor().view), !fieldSchema(schema, path)?.required);
    if (value !== null) {
        await chosen(blockValueChanged({ blockId: block.id, path, value: value || null }));
    }
}

/** A new entry of a list: empty — or, when it needs a picture, with the one chosen (null when cancelled). */
async function newEntry(block, list) {
    const picture = requiredPicture(editor().schemas[block.type], list);
    if (!picture) {
        return {};
    }
    const mediaId = await pickMedia({ language: store.getState().site.site.defaultLanguage, kind: picture.accept });
    if (!mediaId) {
        return null;
    }
    // names of newly uploaded media for the side panel
    await store.dispatch(loadEditorMedia());
    return { [picture.name]: mediaId };
}

/**
 * An entry whose texts are typed in the page (a question of the FAQ): added empty — the cursor goes into it —, moved,
 * or removed (after asking, when it has texts).
 */
async function changeEntry(block, action, path) {
    if (action === 'entry-add') {
        // an entry that is nothing without its picture (gallery): the picture is chosen first
        const entry = await newEntry(block, path);
        if (entry) {
            await chosen(entryAdded({ blockId: block.id, list: path, entry }));
            const count = blockOf(editor().page, block.id, editor().footer).data[path].length;
            frameEditor()?.focusEntry(block.id, `${path}[${count - 1}]`);
        }
        return;
    }
    const { list, index } = entryPath(path);
    if (action === 'entry-remove') {
        if (!entryIsEmpty(block.data[list][index]) && !await confirmDialog({ title: get(`editor.inlineEntry.${block.type}.removeTitle`),
            text: get(`editor.inlineEntry.${block.type}.removeText`), confirmLabel: get('editor.inlineEntry.removeConfirm') })) {
            return;
        }
        await chosen(blockListChanged({ blockId: block.id, list, change: 'remove', index }));
        return;
    }
    const change = action === 'entry-up' ? 'up' : 'down';
    await chosen(blockListChanged({ blockId: block.id, list, change, index }));
}

/** The blocks a block stands among: those of the page, or those of the footer. */
const blocksAround = (blockId) => holderOf(editor().page, editor().footer, { blockId }).content.blocks;

/**
 * A component at a place of the page — or of the footer (footer: true, only its own components) —, chosen from the list of components; the
 * cursor goes into it.
 */
export async function insertBlock(position, footer = false) {
    const all = Object.values(editor().schemas);
    const type = footer ? await addBlockDialog(schemasOf(all, COMPONENT_PLACE.FOOTER), FOOTER_GROUPS) : await addBlockDialog(schemasOf(all, COMPONENT_PLACE.PAGE));
    if (!type) {
        return;
    }
    await chosen(blockInserted({ position, type, footer }));
    const blockId = editor().insertedId;
    frameEditor()?.scrollTo(blockId);
    frameEditor()?.doc.querySelector(`[data-cayu-block="${blockId}"] .cayu-editable`)?.focus();
}

async function deleteBlock(block) {
    const schema = editor().schemas[block.type];
    const name = schema ? componentName(schema, get, document.documentElement.lang) : get('editor.unknownComponent');
    if (await confirmDialog({ title: get('editor.deleteTitle'), text: get('editor.deleteText', { name }), confirmLabel: get('pages.delete.confirm'),
        danger: true })) {
        await chosen(blockRemoved({ blockId: block.id }));
    }
}

/** A component one place up or down — the preview keeps it in sight. */
async function moveOneStep(blockId, delta) {
    const blocks = blocksAround(blockId);
    const target = blocks.findIndex(block => block.id === blockId) + delta;
    if (target >= 0 && target < blocks.length) {
        await chosen(blockMoved({ blockId, delta }));
        frameEditor()?.scrollTo(blockId);
    }
}

/** A component dragged to another place in the page or the footer (insertAt in the order before). */
export async function dropBlock(blockId, insertAt) {
    const index = blocksAround(blockId).findIndex(block => block.id === blockId);
    const target = insertAt > index ? insertAt - 1 : insertAt;
    if (target !== index) {
        await chosen(blockDropped({ blockId, insertAt }));
        frameEditor()?.scrollTo(blockId);
    }
}

/** An option changed in the page itself, e.g. the image width dragged with its handle — the keyboard stays on the handle (EditorPage.refreshPreview keeps the focus). */
export async function dragOption(blockId, name, value) {
    await chosen(blockOptionDragged({ blockId, name, value }));
}

/** This page saved first, then another page of the admin. */
async function leaveTo(path) {
    await saveNow();
    Router.go(path);
}

/**
 * "+ New post" in the latest-posts component: the post is created (a draft), joins the chosen posts when they are
 * chosen by hand, and opens in the editor — the back arrow leads here again.
 */
export async function newPost(blockId) {
    const created = await newPageDialog({ language: store.getState().site.site.defaultLanguage, type: PAGE_TYPE.POST });
    if (created) {
        edited(postCreatedFor({ blockId, postId: created.id }));
        await leaveTo(`/admin/pages/${created.id}`);
    }
}

/** The footer as a whole beside the page: its columns and the pages it always links (legal notice, privacy policy). */
function openFooterPanel() {
    store.dispatch(panelOpened({ panel: 'footer' }));
    requestAnimationFrame(() => focusInAdmin(inEditor('.cayu-editor__panel h2')));
}

/** The settings of a block beside the page. */
function openSettings(blockId) {
    store.dispatch(panelOpened({ panel: 'block', selectedId: blockId }));
    requestAnimationFrame(() => focusInAdmin(inEditor('.cayu-editor__panel h2')));
}

/** What a click in the preview asks for (FrameEditor onAction): the action, the block, and a path or id it is about. */
export async function onAction(action, blockId, path) {
    const { page, footer } = editor();
    const block = blockOf(page, blockId, footer);
    const index = blocksAround(blockId).indexOf(block);
    const actions = {
        logo: () => chooseLogoImage(),
        media: () => chooseImage(blockId, path),
        icon: () => chooseIcon(block, path),
        link: () => chooseLink(block, path),
        item: () => editItem(blockId, entryPath(path).list, entryPath(path).index, false),
        'item-add': () => addItem(blockId, path),
        up: () => moveOneStep(blockId, -1),
        down: () => moveOneStep(blockId, 1),
        delete: () => deleteBlock(block),
        settings: () => openSettings(blockId),
        insert: () => insertBlock(index + 1, blocksAround(blockId) === footer?.content.blocks),
        // the footer of every page (ticket #45): a block added at its end, the pages of legal notice and privacy policy chosen beside it
        'footer-insert': () => insertBlock(footer.content.blocks.length, true),
        'footer-settings': () => openFooterPanel(),
        'open-page': () => leaveTo(`/admin/pages/${path}`),
        'menu-add': () => newMenuPage(),
        'menu-move': () => moveMenuEntry(path),
        'menu-entry': () => openMenuEntry(blockId, true),
        'menu-entry-quiet': () => openMenuEntry(blockId, false),
        // the form builder leads back here
        'edit-form': () => leaveTo(`/admin/forms/${path}?page=${page.id}`),
        // a date of the calendar (ticket #32): changed in the dialog of dates, the page shows it anew afterwards
        event: () => openCalendarEvent(block, path),
        'event-add': () => openCalendarEvent(block, null),
        // a note of the pinboard (ticket #55), like the dates
        'pinboard-note': () => openPinboardNote(path),
        'pinboard-note-add': () => openPinboardNote(null),
        'pinboard-note-remove': () => removePinboardNote(path),
        // a post in "latest posts": its texts belong to the post, so it is opened
        post: () => leaveTo(`/admin/pages/${path}`),
    };
    if (action.startsWith('entry-')) {
        await changeEntry(block, action, path);
        return;
    }
    await actions[action]?.();
}

/**
 * The dialog of dates over the editor: a date of the calendar, or (id null) a new one in the categories of the block. When it closes, the preview is
 * made anew — a saved date shows at once where the block shows the calendar.
 */
async function openCalendarEvent(block, id) {
    await store.dispatch(loadEvents());
    const state = store.getState();
    const views = siteViews(state.site.site);
    const event = state.events.list.find(candidate => candidate.id === id) ?? null;
    store.dispatch(eventDialogOpened({ event, views, day: todayOf(new Date()) }));
    if (!event) {
        const choosable = choosableCategories(state.events.categories, state.events.scope).map(category => category.id);
        const categories = (block.data?.categories ?? []).filter(category => choosable.includes(category));
        store.dispatch(draftChanged({ categories }));
    }
    await refreshedOnceClosed('events');
}

/** The notes of the pinboard as they are now — null when refused, the reason shows in the editor. */
async function currentNotes() {
    const loaded = await store.dispatch(loadNotes());
    if (loaded.error) {
        // e.g. somebody limited to areas: the pinboard belongs to the whole website
        store.dispatch(editorRefused(loaded.payload));
        return null;
    }
    return loaded.payload;
}

/** The bin of a note in the page: deleted after asking, the preview shows the pinboard without it. */
async function removePinboardNote(id) {
    const note = (await currentNotes())?.find(candidate => candidate.id === id);
    if (note) {
        const removed = await removeNoteAsked(note);
        if (!removed) {
            return;
        }
        if (removed.error) {
            store.dispatch(editorRefused(removed.payload));
            return;
        }
    }
    // also when somebody else deleted it meanwhile: it goes from the page
    await refreshPreview();
}

/** The dialog of a note over the editor: one of the pinboard, or (id null) a new one. */
async function openPinboardNote(id) {
    const notes = await currentNotes();
    if (!notes) {
        return;
    }
    const note = notes.find(candidate => candidate.id === id) ?? null;
    store.dispatch(noteDialogOpened({ note, views: siteViews(store.getState().site.site), now: new Date() }));
    await refreshedOnceClosed('pinboard');
}

/** Waits until the dialog of this part of the store (events, pinboard) is closed, then makes the preview anew: what was saved shows at once. */
async function refreshedOnceClosed(part) {
    await new Promise((resolve) => {
        const stop = store.subscribe(() => {
            if (!store.getState()[part].dialog) {
                stop();
                resolve();
            }
        });
    });
    await refreshPreview();
}

/** "+ entry" of a list whose entries open in a dialog: an empty one, opened at once. */
async function addItem(blockId, list) {
    store.dispatch(entryAdded({ blockId, list, entry: {} }));
    const count = blockOf(editor().page, blockId, editor().footer).data[list].length;
    await editItem(blockId, list, count - 1, true);
}
