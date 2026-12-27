import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { pageViews } from '../../../shared/utils/views.js';
import { changeAddress, chooseLogo, createAddressFor, loadEditorMedia, makeMap, openEditor, refreshAddresses, removeAddress, draftSaved,
    saveSiteName } from '../control/EditorRequests.js';
import { blockOf, changeList, cropPaths, isOpen, newTranslation, optionsBlock, refusal, saveSucceeded, SAVE_OF, SERVER_FIELDS } from './EditorDraft.js';
import { moveBlock, moveBlockTo, newBlock, writeValue } from './EditorModel.js';
import { applyMenuChange } from './MenuEdit.js';
import { footerBlockId, holderOf } from './FooterEdit.js';
import { OTHER, addressTyped, movedRow } from '../../settings/entity/social.js';
import { ADDRESS_FIELDS } from '../../../shared/contracts.js';
import { editorExtraReducers } from './EditorSliceMore.js';

/**
 * The page being edited (the draft, saved a moment after each change) and what the editor shows of it: the view, the
 * panel beside it and the block chosen, status (saved | unsaved | saving | error), dirty: changed since the last save,
 * savedAt: counts the saves (the preview marks its texts anew), message { key, values }, error: errorInfo. Besides the
 * schemas of the components, the forms, media, icons and addresses to choose from, the accessibility hints of the view,
 * the AI check, the versions (revisions, the one viewing) and the entry of this page in a menu (menuEdit). For an admin
 * also the footer of every page (FooterEdit.js), saved on its own: footerDirty — changed since its last save.
 * addressesAsked, mediaAsked: the newest request for the addresses and for the media.
 */
export const initialState = { pageId: null, loading: true, page: null, schemas: {}, forms: [], media: [], icons: {}, addresses: [], ai: { enabled: false },
    view: null, panel: null, selectedId: null, status: 'saved', dirty: false, savedAt: 0, message: null, error: null, hints: [], revisions: null,
    viewing: null, menuEdit: null, insertedId: null, footer: null, footerDirty: false, addressesAsked: null, mediaAsked: null };

/** Every change of the draft goes through here: unsaved until the next save — of the page, or of the footer when it is about it. */
const edit = (change) => (state, action) => {
    const payload = action.payload ?? {};
    const holder = holderOf(state.page, state.footer, payload);
    change(state, payload, holder);
    if (holder === state.footer) {
        state.footerDirty = true;
    } else {
        state.dirty = true;
    }
    state.status = 'unsaved';
};

/** The block a change is about (payload.blockId). */
const blockIn = (page, payload) => blockOf(page, payload.blockId);

const editorSlice = createSlice({
    name: 'editor',
    initialState,
    reducers: {
        // ── the draft ─────────────────────────────────────────────────────────

        /**
         * A value of a block typed or chosen (in the page or the side panel); options: one of its design options; view: the one it was typed in —
         * the page may still show it while another one is loading.
         */
        blockValueChanged: edit((state, { blockId, path, value, options, view = state.view }, page) => {
            const block = blockIn(page, { blockId });
            const schema = state.schemas[block.type];
            if (options) {
                writeValue(optionsBlock(block), { fields: schema.options }, path, view, value);
            } else {
                writeValue(block, schema, path, view, value);
            }
        }),
        /** Another image (video, subtitles) for a field: a section chosen in the old one does not fit the new one. */
        mediaChosen: edit((state, { blockId, path, mediaId }, page) => {
            const block = blockIn(page, { blockId });
            const schema = state.schemas[block.type];
            writeValue(block, schema, path, state.view, mediaId);
            cropPaths(schema, path).forEach(cropPath => writeValue(block, schema, cropPath, state.view, null));
        }),
        /** A map made from the address of a block: the picture and where it was made for. */
        mapCreated: edit((state, { blockId, path, mediaId, lat, lon, address }, page) => {
            const block = blockIn(page, { blockId });
            writeValue(block, state.schemas[block.type], path, state.view, mediaId);
            Object.assign(block.data, { lat, lon, mapAddress: address });
        }),
        /** An option changed in the page itself, e.g. the image width dragged with its handle. */
        blockOptionDragged: edit((state, { blockId, name, value }, page) => {
            const block = blockIn(page, { blockId });
            block.options = { ...(block.options ?? {}), [name]: value };
        }),
        /** In which views a block shows (all, or only in plain or easy language). */
        blockShowChosen: edit((state, { blockId, show, all }, page) => {
            const block = blockIn(page, { blockId });
            if (show === all) {
                delete block.show;
            } else {
                block.show = show;
            }
        }),
        /** An entry of a list up, down, removed, or an empty one added (see EditorDraft.changeList). */
        blockListChanged: edit((state, { blockId, list, change, index }, page) => {
            changeList(blockIn(page, { blockId }), list, change, index);
        }),
        /** An entry of a list back as it was (its dialog cancelled): the changes typed in it are gone. */
        entryRestored: edit((state, { blockId, list, index, entry }, page) => {
            blockIn(page, { blockId }).data[list][index] = entry;
        }),
        /** An entry added at the end of a list — empty, or with the picture chosen for it. */
        entryAdded: edit((state, { blockId, list, entry }, page) => {
            const block = blockIn(page, { blockId });
            block.data = block.data ?? {};
            block.data[list] = [...(block.data[list] ?? []), entry];
        }),
        /** A new component at a place (index) of the page or the footer (footer: true); insertedId: to scroll to it. */
        blockInserted: edit((state, { position, type, footer }, page) => {
            const block = newBlock(state.schemas[type], page.content.blocks);
            if (footer) {
                block.id = footerBlockId(page.content.blocks);
            }
            page.content.blocks.splice(position, 0, block);
            state.insertedId = block.id;
        }),
        /** A component one place up (delta -1) or down (+1). */
        blockMoved: edit((state, { blockId, delta }, page) => {
            const blocks = page.content.blocks;
            moveBlock(blocks, blocks.findIndex(block => block.id === blockId), delta);
        }),
        /** A component dragged to another place (insertAt in the order before). */
        blockDropped: edit((state, { blockId, insertAt }, page) => {
            const blocks = page.content.blocks;
            moveBlockTo(blocks, blocks.findIndex(block => block.id === blockId), insertAt);
        }),
        blockRemoved: edit((state, { blockId }, page) => {
            page.content.blocks = page.content.blocks.filter(block => block.id !== blockId);
            if (state.selectedId === blockId) {
                Object.assign(state, { panel: null, selectedId: null });
            }
        }),
        /** A page of the legal notice or the privacy policy chosen for the footer (kind: imprint | privacy). */
        footerLegalChosen: edit((state, { kind, pageId }, footer) => {
            footer.legal[kind] = pageId || null;
        }),
        /** How many columns the footer has side by side (one of FOOTER_COLUMNS). */
        footerColumnsChosen: edit((state, { columns }, footer) => {
            footer.columns = columns;
        }),
        /** The colour of the footer (one of FOOTER_TONES): light like the page or dark. */
        footerToneChosen: edit((state, { tone }, footer) => {
            footer.tone = tone;
        }),
        /**
         * The social media profiles of the footer (a draft, online with the footer): one more, its address typed (the platform follows until chosen),
         * its platform chosen, removed, moved.
         */
        footerSocialAdded: edit((state, payload, footer) => {
            footer.social.push({ platform: OTHER, url: '', chosen: false });
        }),
        footerSocialAddressTyped: edit((state, { index, url }, footer) => {
            footer.social[index] = addressTyped(footer.social[index], url);
        }),
        footerSocialPlatformChosen: edit((state, { index, platform }, footer) => {
            footer.social[index] = { ...footer.social[index], platform, chosen: true };
        }),
        footerSocialRemoved: edit((state, { index }, footer) => {
            footer.social.splice(index, 1);
        }),
        footerSocialMoved: edit((state, { index, to }, footer) => {
            footer.social = movedRow(footer.social, index, to);
        }),
        /** A text of the page itself typed in the page (its title, a post's short text), in the view shown there; a page keeps its title. */
        pageFieldTyped: (state, { payload: { name, value, view = state.view } }) => {
            const translation = state.page.translations[view];
            if (!translation || (name === 'title' && !value)) {
                return;
            }
            translation[name] = value || null;
            Object.assign(state, { dirty: true, status: 'unsaved' });
        },
        /** Title or address of the view in the page settings (an emptied address is none). */
        translationChanged: edit((state, { key, value }, page) => {
            page.translations[state.view][key] = value === '' && key !== 'title' ? null : value;
        }),
        postDateChosen: edit((state, { iso }, page) => {
            page.postDate = iso;
        }),
        viewAdded: edit((state, { view, defaultLanguage }, page) => {
            page.translations[view] = newTranslation(page, defaultLanguage, view);
        }),
        /** A view removed; when it was shown, the first one left is shown. */
        viewRemoved: edit((state, { view, site }, page) => {
            delete page.translations[view];
            if (state.view === view) {
                state.view = pageViews(page, site)[0];
            }
        }),
        /** A post written from latest posts: it joins the posts chosen by hand. */
        postCreatedFor: edit((state, { blockId, postId }, page) => {
            const block = blockIn(page, { blockId });
            block.data = block.data ?? {};
            if (block.data.selection === 'chosen') {
                block.data.posts = [...(block.data.posts ?? []), postId];
            }
        }),
        /** The address a contact box shows (null: the main one). */
        addressShown: edit((state, { blockId, addressId }, page) => {
            const block = blockIn(page, { blockId });
            block.data = block.data ?? {};
            if (addressId) {
                block.data.address = addressId;
            } else {
                delete block.data.address;
            }
        }),

        /** A change of the menu in the panel beside the page (see MenuEdit.js) — saved at once by EditorMenu.changeMenu. */
        menuEntryChanged: (state, { payload: change }) => {
            const edit = state.menuEdit;
            applyMenuChange(edit.items, change);
            // this page's entry may stand elsewhere now — or be gone (the panel closes then)
            edit.entryIndex = edit.items.findIndex(item => item.pageId === state.page.id);
        },

        // ── what the editor shows ─────────────────────────────────────────────

        viewChosen: (state, { payload: view }) => {
            state.view = view;
        },
        /** The panel beside the page (block, page, menu, versions) — leaving an earlier version that was shown. */
        panelOpened: (state, { payload: { panel, selectedId = null } }) => {
            Object.assign(state, { panel, selectedId, viewing: null });
            if (panel === 'versions') {
                state.revisions = null;
            }
        },
        /** An earlier version looked at in the preview (null: back to the draft). */
        revisionShown: (state, { payload: revision }) => {
            Object.assign(state, { viewing: revision, message: null });
        },
        panelClosed: (state) => {
            Object.assign(state, { panel: null, selectedId: null, viewing: null, menuEdit: null });
        },
        /** What the editor says (done, or why not — a hint found here rather than by the server). */
        editorSaid: (state, { payload }) => {
            Object.assign(state, { message: payload, error: null });
        },
        editorRefused: (state, { payload }) => {
            Object.assign(state, { error: payload, message: null });
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openEditor.pending, (state, { meta }) => ({ ...initialState, pageId: meta.arg.pageId }))
            // another page opened meanwhile: the answer about the one before is no longer wanted
            .addCase(openEditor.fulfilled, (state, { payload, meta }) => {
                if (meta.arg.pageId === state.pageId) {
                    Object.assign(state, { loading: false, ...payload });
                }
            })
            .addCase(openEditor.rejected, (state, { payload, meta }) => {
                if (meta.arg.pageId === state.pageId) {
                    Object.assign(state, { loading: false, error: payload });
                }
            })
            // the draft as it is now goes to the server: changes meanwhile make it unsaved again
            .addCase(draftSaved.pending, (state, { meta }) => {
                if (isOpen(state, meta.arg.page.id)) {
                    state.dirty = false;
                }
            })
            .addCase(draftSaved.fulfilled, (state, { payload: saved, meta }) => {
                if (isOpen(state, meta.arg.page.id)) {
                    SERVER_FIELDS.forEach(field => {
                        state.page[field] = saved[field];
                    });
                    saveSucceeded(state, SAVE_OF.PAGE);
                }
            })
            .addCase(draftSaved.rejected, (state, { payload, meta }) => {
                const { page } = meta.arg;
                if (isOpen(state, page.id)) {
                    Object.assign(state, { dirty: true, status: 'error', error: { ...payload, fromSave: SAVE_OF.PAGE } });
                } else {
                    // left already: its changes are lost — said on the page open now, with its name
                    state.error = refusal('editor.leftNotSaved', { title: Object.values(page.translations)[0].title });
                }
            })
            .addCase(loadEditorMedia.pending, (state, { meta }) => {
                state.mediaAsked = meta.requestId;
            })
            // an older list may lack the file uploaded last
            .addCase(loadEditorMedia.fulfilled, (state, { payload: media, meta }) => {
                if (meta.requestId === state.mediaAsked) {
                    state.media = media;
                }
            })
            .addCase(refreshAddresses.pending, (state, { meta }) => {
                state.addressesAsked = meta.requestId;
            })
            // only the newest list counts: an older one may be answered later
            .addCase(refreshAddresses.fulfilled, (state, { payload: addresses, meta }) => {
                if (state.addressesAsked === meta.requestId) {
                    state.addresses = addresses;
                }
            })
            // in the store at once: the next field changed is saved together with this one
            .addCase(changeAddress.fulfilled, (state, { payload: saved }) => {
                const address = state.addresses.find(({ id }) => id === saved.id);
                ADDRESS_FIELDS.forEach(field => {
                    address[field] = saved[field];
                });
            })
            .addCase(makeMap.pending, (state) => {
                Object.assign(state, { error: null, message: { key: 'editor.mapCreating', values: {} } });
            })
            .addCase(makeMap.fulfilled, (state) => {
                state.message = { key: 'editor.mapCreated', values: {} };
            });
        // the requests of the website itself (name, logo, addresses) only say when they fail
        [saveSiteName, chooseLogo, changeAddress, createAddressFor, removeAddress, makeMap].forEach(thunk => builder
            .addCase(thunk.rejected, (state, { payload }) => {
                Object.assign(state, { error: payload, message: null });
            }));
        editorExtraReducers(builder);
    },
});

export const { blockValueChanged, mediaChosen, mapCreated, blockOptionDragged, blockShowChosen, blockListChanged, entryAdded, entryRestored, blockInserted, blockMoved,
    blockDropped, blockRemoved, pageFieldTyped, translationChanged, postDateChosen, viewAdded, viewRemoved, postCreatedFor, addressShown, footerLegalChosen, footerColumnsChosen, footerToneChosen,
    footerSocialAdded, footerSocialAddressTyped, footerSocialPlatformChosen, footerSocialRemoved, footerSocialMoved, viewChosen,
    panelOpened, panelClosed, revisionShown, editorSaid, editorRefused, menuEntryChanged } = editorSlice.actions;
export default editorSlice.reducer;
