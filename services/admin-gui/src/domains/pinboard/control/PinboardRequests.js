import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put, remove } from '../../../shared/services/Action.js';
import { loadHomePage, loadPages, loadSite } from '../../pages/control/PageControl.js';
import { toRequest } from '../entity/PinboardModel.js';

const NOTES = '/api/admin/pinboard-notes';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like events)

/** The notes — and the settings and pages, for the language views and for what a note links to. */
export const loadNotes = createAsyncThunk('pinboard/load', async (_, { rejectWithValue }) => {
    try {
        const [notes] = await Promise.all([get(NOTES), loadSite(), loadPages(), loadHomePage()]);
        return notes.data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** The note of the open dialog: new or changed; the list is loaded again. */
export const saveNote = createAsyncThunk('pinboard/save', async (_, { getState, dispatch, rejectWithValue }) => {
    const { draft } = getState().pinboard.dialog;
    const body = toRequest(draft);
    try {
        if (draft.id) {
            await put(`${NOTES}/${draft.id}`, body);
        } else {
            await post(NOTES, body);
        }
        dispatch(loadNotes());
        return { title: Object.values(body.texts)[0]?.title ?? '' };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});

export const removeNote = createAsyncThunk('pinboard/remove', async ({ id, title }, { dispatch, rejectWithValue }) => {
    try {
        await remove(`${NOTES}/${id}`);
        dispatch(loadNotes());
        return { title };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
