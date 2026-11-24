import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openMenus, saveMenuOf } from '../control/MenuRequests.js';
import { addEntry, indent, moveEntry, outdent, removeEntry } from './MenuModel.js';
import { newEntry, withPage, withTarget } from './MenuEntries.js';

/**
 * The menu page: both menus as drafts (changed in place by MenuModel — the reducers work on a copy, Immer), which
 * one is changed and not saved yet (dirty), the icons, added: the entry just added ({ menu, index }: the page puts the
 * cursor into it), saved: the menu just saved (the page names it), error: errorInfo.
 */
const initialState = { loading: true, menus: {}, dirty: {}, icons: null, added: null, saved: null, error: null };

/** Every change of a menu: it is not saved any more, the message of the last saving goes. */
function edited(state, menu) {
    state.dirty[menu] = true;
    state.saved = null;
    state.added = null;
}

const menuSlice = createSlice({
    name: 'menu',
    initialState,
    reducers: {
        entryMoved: (state, { payload: { menu, index, direction } }) => {
            moveEntry(state.menus[menu], index, direction);
            edited(state, menu);
        },
        entryIndented: (state, { payload: { menu, index } }) => {
            indent(state.menus[menu], index);
            edited(state, menu);
        },
        entryOutdented: (state, { payload: { menu, index } }) => {
            outdent(state.menus[menu], index);
            edited(state, menu);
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
            .addCase(saveMenuOf.pending, (state) => {
                state.saved = null;
                state.error = null;
            })
            .addCase(saveMenuOf.fulfilled, (state, { payload: menu }) => {
                state.dirty[menu] = false;
                state.saved = menu;
            })
            .addCase(saveMenuOf.rejected, (state, { payload }) => {
                state.error = payload;
            });
    },
});

export const { entryMoved, entryIndented, entryOutdented, entryRemoved, entryAdded, targetChosen, pageChosen, entryChanged, labelTyped } = menuSlice.actions;
export default menuSlice.reducer;
