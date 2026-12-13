import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import { MENU } from '../../../shared/contracts.js';
import { loadMenu } from '../../pages/control/PageControl.js';

const USERS = '/api/admin/users';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** All people who may sign in — and the main menu, for the names of their areas. */
export const loadUsers = createAsyncThunk('users/load', async (_, { dispatch, rejectWithValue }) => {
    dispatch(loadAreaMenu());
    dispatch(loadDateCategories());
    try {
        return (await get(USERS)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The main menu: the column of the areas names them by their entries (ticket #34). */
export const loadAreaMenu = createAsyncThunk('users/areaMenu', async (_, { rejectWithValue }) => {
    try {
        return await loadMenu(MENU.MAIN);
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The categories of dates: the column "Termine" names them, the dialog offers them (ticket #32). */
export const loadDateCategories = createAsyncThunk('users/dateCategories', async (_, { rejectWithValue }) => {
    try {
        return (await get('/api/admin/event-categories')).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The categories of dates chosen in the dialog (none: all dates again); the list is loaded again. */
export const saveDateCategories = createAsyncThunk('users/saveDateCategories', async (_, { getState, dispatch, rejectWithValue }) => {
    const { user, chosen } = getState().users.dateCategories;
    try {
        await put(`${USERS}/${user.id}/event-categories`, { categories: chosen });
        dispatch(loadUsers());
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A new person from the draft: the link of the invitation comes back (once — the server keeps only its hash). */
export const inviteUser = createAsyncThunk('users/invite', async (_, { getState, dispatch, rejectWithValue }) => {
    const { draft } = getState().users;
    try {
        const { data } = await post(USERS, { name: draft.name.trim(), role: draft.role });
        dispatch(loadUsers());
        return { name: data.user.name, token: data.inviteToken };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A new link for a person, e.g. for another device. */
export const reinviteUser = createAsyncThunk('users/reinvite', async (user, { dispatch, rejectWithValue }) => {
    try {
        const { data } = await post(`${USERS}/${user.id}/invite`);
        // the list shows until when the new link is valid
        dispatch(loadUsers());
        return { name: user.name, token: data.inviteToken };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The open invitation taken back (ticket #3): the link sent no longer works, the person stays. */
export const withdrawInvite = createAsyncThunk('users/withdrawInvite', async (user, { dispatch, rejectWithValue }) => {
    try {
        await remove(`${USERS}/${user.id}/invite`);
        dispatch(loadUsers());
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** Another role; the list is loaded again either way (a refused change shows the role as it is). */
export const changeRole = createAsyncThunk('users/role', async ({ user, role }, { dispatch, rejectWithValue }) => {
    try {
        await put(`${USERS}/${user.id}`, { name: user.name, role });
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    } finally {
        dispatch(loadUsers());
    }
});

/** The owner hands over to another admin; the list is loaded again either way. */
export const handOverOwner = createAsyncThunk('users/owner', async (user, { dispatch, rejectWithValue }) => {
    try {
        await post(`${USERS}/${user.id}/owner`);
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    } finally {
        dispatch(loadUsers());
    }
});

export const removeUser = createAsyncThunk('users/remove', async (user, { rejectWithValue }) => {
    try {
        await remove(`${USERS}/${user.id}`);
        return { id: user.id, name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The dialog of the areas of a person (ticket #34): the main menu to choose from — an area is an entry with its sub-entries. */
export const openAreas = createAsyncThunk('users/openAreas', async (user, { rejectWithValue }) => {
    try {
        return { user, menu: await loadMenu(MENU.MAIN) };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The areas chosen in the dialog (none: the whole website again); the list is loaded again. */
export const saveAreas = createAsyncThunk('users/saveAreas', async (_, { getState, dispatch, rejectWithValue }) => {
    const { user, pages } = getState().users.areas;
    try {
        await put(`${USERS}/${user.id}/areas`, { pages });
        dispatch(loadUsers());
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** The mail address of a person from the dialog ("" = none); mails of the four-eyes principle go there (ticket #8). */
export const saveMail = createAsyncThunk('users/saveMail', async (_, { getState, dispatch, rejectWithValue }) => {
    const { user, address } = getState().users.mail;
    try {
        await put(`${USERS}/${user.id}/mail`, { address: address.trim() });
        dispatch(loadUsers());
        return { name: user.name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A person of the editorial team may review the changes of others, or no longer; the list is loaded again either way. */
export const changeReviewer = createAsyncThunk('users/reviewer', async ({ user, reviewer }, { dispatch, rejectWithValue }) => {
    try {
        await put(`${USERS}/${user.id}/reviewer`, { reviewer });
        return { name: user.name, reviewer };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    } finally {
        dispatch(loadUsers());
    }
});
