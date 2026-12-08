import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import { loadSite } from '../../settings/control/SettingsControl.js';
import { toRequest } from '../entity/EventModel.js';

const EVENTS = '/api/admin/events';
const CATEGORIES = '/api/admin/event-categories';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like users)

/** The dates the person may change, all categories, which of them are the person's (scope) — and the settings, for the language views. */
export const loadEvents = createAsyncThunk('events/load', async (_, { rejectWithValue }) => {
    try {
        const [events, categories, scope] = await Promise.all([get(EVENTS), get(CATEGORIES), get(`${EVENTS}/scope`), loadSite()]);
        return { events: events.data, categories: categories.data, scope: scope.data };
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The date of the open dialog: new or changed; the list is loaded again. */
export const saveEvent = createAsyncThunk('events/save', async (_, { getState, dispatch, rejectWithValue }) => {
    const { draft } = getState().events.dialog;
    const body = toRequest(draft);
    try {
        if (draft.id) {
            await put(`${EVENTS}/${draft.id}`, body);
        } else {
            await post(EVENTS, body);
        }
        dispatch(loadEvents());
        return { title: Object.values(body.titles)[0] ?? '' };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const removeEvent = createAsyncThunk('events/remove', async ({ id, title }, { dispatch, rejectWithValue }) => {
    try {
        await remove(`${EVENTS}/${id}`);
        dispatch(loadEvents());
        return { title };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** A new category with its name in the view of the admin's language list (the first view of the website). */
export const createCategory = createAsyncThunk('events/createCategory', async ({ view, name }, { dispatch, rejectWithValue }) => {
    try {
        await post(CATEGORIES, { names: { [view]: name } });
        dispatch(loadEvents());
        return { name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

/** Another name in one view; the names in the other views stay. */
export const renameCategory = createAsyncThunk('events/renameCategory', async ({ category, view, name }, { dispatch, rejectWithValue }) => {
    try {
        await put(`${CATEGORIES}/${category.id}`, { names: { ...category.names, [view]: name } });
        dispatch(loadEvents());
        return { name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const removeCategory = createAsyncThunk('events/removeCategory', async ({ id, name }, { dispatch, rejectWithValue }) => {
    try {
        await remove(`${CATEGORIES}/${id}`);
        dispatch(loadEvents());
        return { name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
