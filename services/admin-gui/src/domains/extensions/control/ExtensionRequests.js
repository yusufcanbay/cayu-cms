import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get } from '../../../shared/services/Action.js';

const EXTENSIONS = '/api/admin/extensions';

// own file: the slice needs it for its extraReducers

/** The entries of other programs next to CaYu for the side bar (none while the frame for other programs is off). */
export const loadExtensions = createAsyncThunk('extensions/load', async (_, { rejectWithValue }) => {
    try {
        return (await get(EXTENSIONS)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});
