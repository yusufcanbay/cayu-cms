import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { ROLE } from '../../../shared/contracts.js';
import { changeRole, handOverOwner, inviteUser, loadAreaMenu, loadUsers, openAreas, reinviteUser, removeUser, saveAreas } from '../control/UsersRequests.js';

/** The people by id, in the order the server sends them. */
const usersAdapter = createEntityAdapter();

/** A new person is an editor unless chosen otherwise. */
const emptyDraft = () => ({ name: '', role: ROLE.EDITOR });

/**
 * The page of the people: the list, the draft of an invitation, the link just made ({ name, token }; the page builds the
 * address), message { key, values }, error: errorInfo;
 * areas: the open dialog of the areas of a person ({ user, menu, pages = the chosen tops, saving }) or null; menu: the main menu, for the
 * names of the areas in the list.
 */
const initialState = usersAdapter.getInitialState({ loading: true, draft: emptyDraft(), link: null, message: null, error: null, areas: null, menu: [] });

function said(state, key, values) {
    state.message = { key, values };
    state.error = null;
}

function failed(state, { payload }) {
    state.error = payload;
}

function linkMade(state, { payload: link }) {
    state.link = link;
    state.message = null;
    state.error = null;
}

const usersSlice = createSlice({
    name: 'users',
    initialState,
    reducers: {
        /** Name or role of the invitation typed or chosen. */
        inviteDraftChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
        /** A page in the dialog of the areas ticked or unticked. */
        areaToggled: (state, { payload: pageId }) => {
            const pages = state.areas.pages;
            state.areas.pages = pages.includes(pageId) ? pages.filter(page => page !== pageId) : [...pages, pageId];
        },
        areasClosed: (state) => {
            state.areas = null;
        },
        linkCopied: (state) => {
            said(state, 'users.copied', {});
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadUsers.fulfilled, (state, { payload: users }) => {
                state.loading = false;
                usersAdapter.setAll(state, users);
            })
            .addCase(loadAreaMenu.fulfilled, (state, { payload: menu }) => {
                state.menu = menu;
            })
            // without the menu the areas are only counted (areaNames)
            .addCase(loadAreaMenu.rejected, (state) => {
                state.menu = [];
            })
            .addCase(loadUsers.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(inviteUser.fulfilled, (state, action) => {
                linkMade(state, action);
                state.draft = emptyDraft();
            })
            .addCase(inviteUser.rejected, failed)
            .addCase(reinviteUser.fulfilled, linkMade)
            .addCase(reinviteUser.rejected, failed)
            .addCase(changeRole.fulfilled, (state, { payload: { name } }) => said(state, 'users.roleChanged', { name }))
            .addCase(changeRole.rejected, failed)
            .addCase(handOverOwner.fulfilled, (state, { payload: { name } }) => said(state, 'users.ownerHandedOver', { name }))
            .addCase(handOverOwner.rejected, failed)
            .addCase(openAreas.fulfilled, (state, { payload: { user, menu } }) => {
                state.areas = { user, menu, pages: [...user.areas], saving: false };
            })
            .addCase(openAreas.rejected, failed)
            .addCase(saveAreas.pending, (state) => {
                state.areas.saving = true;
            })
            .addCase(saveAreas.fulfilled, (state, { payload: { name } }) => {
                state.areas = null;
                said(state, 'users.areasChanged', { name });
            })
            .addCase(saveAreas.rejected, (state, action) => {
                state.areas.saving = false;
                failed(state, action);
            })
            .addCase(removeUser.fulfilled, (state, { payload: { id, name } }) => {
                usersAdapter.removeOne(state, id);
                said(state, 'users.removed', { name });
                state.link = null;
            })
            .addCase(removeUser.rejected, failed);
    },
});

/** The people as a list (the store keeps them by id). */
export const { selectAll: selectUsers } = usersAdapter.getSelectors();

/** The address of an invitation: the token after #, so it never reaches a server log. */
export const inviteUrl = (origin, token) => `${origin}/admin/invite#${token}`;

/** How a person signs in, as the badges of the list: invitation still open, devices with a passkey, password + code. */
export function loginKinds(user) {
    return { pending: user.passkeys === 0 && !user.password, devices: user.passkeys > 0, password: Boolean(user.password) };
}

export const { areaToggled, areasClosed, inviteDraftChanged, linkCopied } = usersSlice.actions;
export default usersSlice.reducer;

/** The roles one chooses for a person — the owner is not chosen, it is handed over. */
export const CHOOSABLE_ROLES = [ROLE.ADMIN, ROLE.EDITOR];

/** The owner's account is theirs alone: others see it, but do not change its role, links or removal (the server refuses it too). */
export const ownerOfOthers = (user) => Boolean(user.owner) && !user.me;

/** The owner hands over only to another admin who can already sign in. */
export function canHandOverTo(meIsOwner, user) {
    const kinds = loginKinds(user);
    return Boolean(meIsOwner) && !user.me && user.role === ROLE.ADMIN && (kinds.devices || kinds.password);
}

/** The entries of the main menu that can be an area — those with a page (a link elsewhere has no pages below it). */
export const areaChoices = (menu) => menu.filter(entry => entry.pageId);

/** Label of a menu entry in any language (the menu has one per language). */
export const entryLabel = (entry) => Object.values(entry.labels)[0] || entry.url || '…';

/** The names of the chosen areas, in the order of the menu; an area no longer in the menu is left out. */
export function areaNames(menu, areas) {
    return areaChoices(menu).filter(entry => areas.includes(entry.pageId)).map(entryLabel);
}
