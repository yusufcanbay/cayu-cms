import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { askForUpdate, loadVersion } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs it for its extraReducers (like HealthRequests)

/** What runs and what is new (on opening the settings). */
export const checkVersion = createAsyncThunk('version/check', async (_, { rejectWithValue }) => {
    try {
        return await loadVersion();
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'settings.version.loadFailed'));
    }
});

/** "Update now": the server starts it within a few minutes; the answer is the new state (requested). Offer changed meanwhile → loaded anew. */
export const requestUpdate = createAsyncThunk('version/request', async (version, { dispatch, rejectWithValue }) => {
    try {
        return await askForUpdate(version);
    } catch (err) {
        dispatch(checkVersion());
        return rejectWithValue(errorInfo(err));
    }
});
