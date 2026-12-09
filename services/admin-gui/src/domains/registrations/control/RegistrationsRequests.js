import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, remove } from '../../../shared/services/Action.js';
import { loadSite } from '../../settings/control/SettingsControl.js';

const REGISTRATIONS = '/api/admin/registrations';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like events)

/** Every date with registration the person may change, with its places — and the settings, for the language views. */
export const loadRegistrations = createAsyncThunk('registrations/load', async (_, { rejectWithValue }) => {
    try {
        const [overview] = await Promise.all([get(REGISTRATIONS), loadSite()]);
        return overview.data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** One date with the people who signed up. */
export const loadRegistrationDetails = createAsyncThunk('registrations/details', async (eventId, { rejectWithValue }) => {
    try {
        const { data } = await get(`${REGISTRATIONS}/${eventId}`);
        return data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Somebody signed off by the people running the website ({ eventId, id, name }); the date is loaded again. */
export const removeRegistration = createAsyncThunk('registrations/remove', async ({ eventId, id, name }, { dispatch, rejectWithValue }) => {
    try {
        await remove(`${REGISTRATIONS}/${eventId}/${id}`);
        dispatch(loadRegistrationDetails(eventId));
        dispatch(loadRegistrations());
        return { name };
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
