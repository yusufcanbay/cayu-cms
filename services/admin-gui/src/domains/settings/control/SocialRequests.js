import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';
import { socialBody } from '../entity/social.js';

const SOCIAL = '/api/admin/social';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like audit)

/** The website's social media links (ticket #28). */
export const openSocial = createAsyncThunk('social/open', async (_, { rejectWithValue }) => {
    try {
        return (await get(SOCIAL)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Saved: the server makes the website again, the footer shows the links. */
export const saveSocial = createAsyncThunk('social/save', async (_, { getState, rejectWithValue }) => {
    try {
        return (await put(SOCIAL, socialBody(getState().social.rows))).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
