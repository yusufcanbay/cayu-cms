import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { ROLE } from '../../../shared/contracts.js';
import { changeRole, handOverOwner, inviteUser, loadAreaMenu, loadDateCategories, loadUsers, openAreas, reinviteUser, removeUser, withdrawInvite, saveAreas, changeReviewer, saveDateCategories,
    saveMail } from '../control/UsersRequests.js';

/** The people by id, in the order the server sends them. */
const usersAdapter = createEntityAdapter();

/** A new person is an editor unless chosen otherwise. */
const emptyDraft = () => ({ name: '', role: ROLE.EDITOR });

/**
 * The page of the people: the list, the draft of an invitation, the link just made ({ name, token }; the page builds the
 * address), message { key, values }, error: errorInfo, request: the list asked for last (every change loads it again, only the newest answer counts);
 * areas: the open dialog of the areas of a person ({ user, menu, pages = the chosen tops, saving }) or null; menu: the main menu, for the
 * names of the areas in the list (null: not loaded); mail: the open dialog of the mail address of a person ({ user, address, saving }) or null;
 * categories: the categories of dates (ticket #32; null: not loaded), dateCategories: their open dialog for a person ({ user, chosen, saving }) or null.
 */
const initialState = usersAdapter.getInitialState({ loading: true, draft: emptyDraft(), link: null, message: null, error: null, areas: null, menu: null, mail: null,
    categories: null, dateCategories: null, request: null });

/** What changing "darf freigeben" says. */
export const reviewerMessage = (reviewer) => (reviewer ? 'users.reviewerOn' : 'users.reviewerOff');

/** Only the editorial team gets "darf freigeben" — admins review anyway (ticket #8). */
export const choosesReviewer = (user) => user.role === ROLE.EDITOR;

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
        /** The page opened (again): no message left of the last time. */
        usersPageOpened: (state) => {
            Object.assign(state, { message: null, error: null });
        },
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
        /** The address or "Hinzufügen" clicked: the dialog with the address as it is. */
        mailDialogOpened: (state, { payload: user }) => {
            state.mail = { user, address: user.mail ?? '', saving: false };
            state.error = null;
        },
        mailAddressTyped: (state, { payload }) => {
            state.mail.address = payload;
        },
        mailDialogClosed: (state) => {
            state.mail = null;
        },
        dateCategoriesOpened: (state, { payload: user }) => {
            // as with the areas: a deleted one does not stay in the choice unseen
            state.dateCategories = { user, chosen: existingCategories(state.categories, user.eventCategories), saving: false };
            state.error = null;
        },
        dateCategoryToggled: (state, { payload: id }) => {
            const chosen = state.dateCategories.chosen;
            state.dateCategories.chosen = chosen.includes(id) ? chosen.filter(category => category !== id) : [...chosen, id];
        },
        dateCategoriesClosed: (state) => {
            state.dateCategories = null;
        },
        linkCopied: (state) => {
            said(state, 'users.copied', {});
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(loadUsers.pending, (state, { meta }) => {
                state.request = meta.requestId;
            })
            .addCase(loadUsers.fulfilled, (state, { payload: users, meta }) => {
                if (meta.requestId === state.request) {
                    state.loading = false;
                    usersAdapter.setAll(state, users);
                }
            })
            // a late answer is the same: nothing on this page changes the menu
            .addCase(loadAreaMenu.fulfilled, (state, { payload: menu }) => {
                state.menu = menu;
            })
            // without the menu the areas are only counted (UsersPage)
            .addCase(loadAreaMenu.rejected, (state) => {
                state.menu = null;
            })
            .addCase(loadUsers.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, error: payload });
                }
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
                // one that is no longer in the menu cannot be unticked, so it does not stay in the choice unseen
                state.areas = { user, menu, pages: areasInMenu(menu, user.areas), saving: false };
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
            // a late answer is the same: nothing on this page changes the categories
            .addCase(loadDateCategories.fulfilled, (state, { payload: categories }) => {
                state.categories = categories;
            })
            // without the categories they are only counted (UsersPage)
            .addCase(loadDateCategories.rejected, (state) => {
                state.categories = null;
            })
            .addCase(saveDateCategories.pending, (state) => {
                state.dateCategories.saving = true;
            })
            .addCase(saveDateCategories.fulfilled, (state, { payload: { name } }) => {
                state.dateCategories = null;
                said(state, 'users.dateCategoriesChanged', { name });
            })
            .addCase(saveDateCategories.rejected, (state, action) => {
                state.dateCategories.saving = false;
                failed(state, action);
            })
            .addCase(saveMail.pending, (state) => {
                state.mail.saving = true;
            })
            .addCase(saveMail.fulfilled, (state, { payload: { name } }) => {
                state.mail = null;
                said(state, 'users.mailChanged', { name });
            })
            .addCase(saveMail.rejected, (state, action) => {
                state.mail.saving = false;
                failed(state, action);
            })
            .addCase(changeReviewer.fulfilled, (state, { payload: { name, reviewer } }) => said(state, reviewerMessage(reviewer), { name }))
            .addCase(changeReviewer.rejected, failed)
            .addCase(removeUser.fulfilled, (state, { payload: { id, name } }) => {
                usersAdapter.removeOne(state, id);
                said(state, 'users.removed', { name });
                state.link = null;
            })
            .addCase(removeUser.rejected, failed)
            .addCase(withdrawInvite.fulfilled, (state, { payload: { name } }) => {
                said(state, 'users.inviteWithdrawn', { name });
                // the link shown above is the one just taken back
                state.link = null;
            })
            .addCase(withdrawInvite.rejected, failed);
    },
});

/** The people as a list (the store keeps them by id). */
export const { selectAll: selectUsers } = usersAdapter.getSelectors();

/** The address of an invitation: the token after #, so it never reaches a server log. */
export const inviteUrl = (origin, token) => `${origin}/admin/invite#${token}`;

/** How a person signs in, as the badges of the list: invitation still open, devices with a passkey, password + code, the login (OIDC). */
export function loginKinds(user) {
    const signsIn = user.passkeys > 0 || Boolean(user.password) || Boolean(user.oidc);
    const open = Boolean(user.inviteUntil);
    return {
        // invited, not come yet: the link still works — or it ran out (or was withdrawn) and a new one is needed
        pending: !signsIn && open,
        expired: !signsIn && !open,
        // signs in already, and a link for another device is open (ticket #3)
        newLink: signsIn && open,
        devices: user.passkeys > 0,
        password: Boolean(user.password),
        oidc: Boolean(user.oidc),
    };
}

export const { areaToggled, areasClosed, dateCategoriesClosed, dateCategoriesOpened, dateCategoryToggled, inviteDraftChanged, linkCopied, mailAddressTyped, mailDialogClosed, mailDialogOpened, usersPageOpened } = usersSlice.actions;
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

/** The chosen areas that are still in the menu — the others were deleted or taken out of it; they still limit the person. */
export const areasInMenu = (menu, areas) => areas.filter(page => areaChoices(menu).some(entry => entry.pageId === page));

/** The names of the chosen areas, in the order of the menu; an area no longer in the menu is left out. */
export function areaNames(menu, areas) {
    return areaChoices(menu).filter(entry => areas.includes(entry.pageId)).map(entryLabel);
}

/** Name of a category of dates in any language. */
export const dateCategoryName = (category) => Object.values(category.names)[0] ?? '…';

/** The chosen categories of dates that still exist — the others were deleted; they still limit the person. Not loaded (null): all of them. */
export const existingCategories = (categories, chosen) => chosen.filter(id => !categories || categories.some(category => category.id === id));

/** The names of the chosen categories of dates, in their order; one that is gone is left out. */
export function dateCategoryNames(categories, chosen) {
    return categories.filter(category => chosen.includes(category.id)).map(dateCategoryName);
}
