import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openMenus, saveMenuOf } from '../control/MenuRequests.js';
import { addEntry, indent, moveEntry, outdent, removeEntry } from './MenuModel.js';
import { newEntry, withPage, withTarget } from './MenuEntries.js';

/**
 * The menu page: both menus as drafts (changed in place by MenuModel — the reducers work on a copy, Immer), which
 * one is changed since it was last sent to the server (dirty) and which one is on its way there (saving), the icons,
 * added: the entry just added ({ menu, index }: the page puts the cursor into it), moved: where the entry last moved or indented is now ({ menu, index }), saved: the menu just saved (the page names it), error: errorInfo.
 */
const initialState = { loading: true, menus: {}, dirty: {}, saving: {}, icons: null, added: null, moved: null, saved: null, error: null };

/** Every change of a menu: it is not saved any more, the message of the last saving goes. */
function edited(state, menu) {
    state.dirty[menu] = true;
    state.saved = null;
    state.added = null;
}

/** An entry changes its place or level (move: a function of MenuModel); its new place is kept, the focus follows it there. */
function moved(state, menu, index, move) {
    const list = state.menus[menu];
    const entry = list[index];
    move(list, index);
    edited(state, menu);
    state.moved = { menu, index: list.indexOf(entry) };
}

const menuSlice = createSlice({
    name: 'menu',
    initialState,
    reducers: {
        entryMoved: (state, { payload: { menu, index, direction } }) => {
            moved(state, menu, index, (list, from) => moveEntry(list, from, direction));
        },
        entryIndented: (state, { payload: { menu, index } }) => {
            moved(state, menu, index, indent);
        },
        entryOutdented: (state, { payload: { menu, index } }) => {
            moved(state, menu, index, outdent);
        },
        entryRemoved: (state, { payload: { menu, index } }) => {
            removeEntry(state.menus[menu], index);
            edited(state, menu);
        },
        /** A new entry: below the entry at parent, or at the end as a main entry. */
        entryAdded: (state, { payload: { menu, parent } }) => {
            const index = addEntry(state.menus[menu], newEntry(), parent);
            edited(state, menu);
            state.added = { menu, index };
        },
        targetChosen: (state, { payload: { menu, index, target } }) => {
            withTarget(state.menus[menu][index], target);
            edited(state, menu);
        },
        /** page: the page chosen ({ id, translations }), or null for none. */
        pageChosen: (state, { payload: { menu, index, page } }) => {
            withPage(state.menus[menu][index], page);
            edited(state, menu);
        },
        /** Link, icon or "as a button" changed. */
        entryChanged: (state, { payload: { menu, index, changes } }) => {
            Object.assign(state.menus[menu][index], changes);
            edited(state, menu);
        },
        labelTyped: (state, { payload: { menu, index, view, label } }) => {
            state.menus[menu][index].labels[view] = label;
            edited(state, menu);
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openMenus.pending, () => initialState)
            .addCase(openMenus.fulfilled, (state, { payload: { menus, icons } }) => {
                Object.assign(state, { loading: false, menus, icons });
            })
            .addCase(openMenus.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            // the menu as it is now goes to the server: changes meanwhile make it unsaved again
            .addCase(saveMenuOf.pending, (state, { meta: { arg: menu } }) => {
                state.dirty[menu] = false;
                state.saving[menu] = true;
                state.saved = null;
                state.error = null;
            })
            .addCase(saveMenuOf.fulfilled, (state, { payload: menu }) => {
                state.saving[menu] = false;
                state.saved = state.dirty[menu] ? null : menu;
            })
            .addCase(saveMenuOf.rejected, (state, { payload, meta: { arg: menu } }) => {
                state.saving[menu] = false;
                state.dirty[menu] = true;
                state.error = payload;
            });
    },
});

/** Whether a menu would lose changes if the page were left now: not saved, or not yet known to be. */
export const hasUnsavedMenu = ({ dirty, saving }) => [dirty, saving].some(menus => Object.values(menus).some(Boolean));

export const { entryMoved, entryIndented, entryOutdented, entryRemoved, entryAdded, targetChosen, pageChosen, entryChanged, labelTyped } = menuSlice.actions;
export default menuSlice.reducer;
