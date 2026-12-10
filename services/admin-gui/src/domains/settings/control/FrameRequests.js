import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';
import { frameBody } from '../entity/FrameSettingsSlice.js';
import { loadExtensions } from '../../extensions/control/ExtensionRequests.js';

const FRAME = '/api/admin/settings/frame';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** The switch of the frame for other programs (assets/frame-<lang>.json). */
export const openFrameSettings = createAsyncThunk('frameSettings/open', async (_, { rejectWithValue }) => {
    try {
        return (await get(FRAME)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Saved: the server makes the website again, with or without the frame. */
export const saveFrameSettings = createAsyncThunk('frameSettings/save', async (_, { dispatch, getState, rejectWithValue }) => {
    try {
        const { data } = await put(FRAME, frameBody(getState().frameSettings.draft));
        // switched on or off: the entries of other programs come or go in the side bar
        dispatch(loadExtensions());
        return data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
