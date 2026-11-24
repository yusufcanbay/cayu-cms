import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo } from '../../../shared/services/Action.js';
import { loadHealth } from './SettingsControl.js';

// own file next to SettingsControl: the slice needs it for its extraReducers (one file would be a cycle, like audit)

/** The checks of the server, asked again (on opening and with the button). */
export const checkHealth = createAsyncThunk('health/check', async (_, { rejectWithValue }) => {
    try {
        return await loadHealth();
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
