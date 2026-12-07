import { createEntityAdapter, createSlice } from '../../../libs/redux-toolkit.esm.js';
import { ROLE } from '../../../shared/contracts.js';
import { changeRole, handOverOwner, inviteUser, loadUsers, reinviteUser, removeUser } from '../control/UsersRequests.js';

/** The people by id, in the order the server sends them. */
const usersAdapter = createEntityAdapter();

/** A new person is an editor unless chosen otherwise. */
const emptyDraft = () => ({ name: '', role: ROLE.EDITOR });

/**
 * The page of the people: the list, the draft of an invitation, the link just made ({ name, token }; the page builds the
 * address), message { key, values }, error: errorInfo.
 */
const initialState = usersAdapter.getInitialState({ loading: true, draft: emptyDraft(), link: null, message: null, error: null });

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

export const { inviteDraftChanged, linkCopied } = usersSlice.actions;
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
