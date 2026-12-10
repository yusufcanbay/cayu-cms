import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, put } from '../../../shared/services/Action.js';
import { registrationSettingsBody } from '../entity/RegistrationSettingsSlice.js';

export const REGISTRATION_SETTINGS = '/api/admin/registrations/settings';

// own file: the slice needs these for its extraReducers (one file with the slice's actions would be a cycle, like frame)

/** The settings of the registration for dates: time to keep, mail to the website, who sees the people, privacy page. */
export const openRegistrationSettings = createAsyncThunk('registrationSettings/open', async (_, { rejectWithValue }) => {
    try {
        return (await get(REGISTRATION_SETTINGS)).data;
    } catch (err) {
        return rejectWithValue(errorInfo(err, 'errors.load'));
    }
});

/** Saved: the server makes the website again (the form of a date names the time to keep and links the privacy page). */
export const saveRegistrationSettings = createAsyncThunk('registrationSettings/save', async (_, { getState, rejectWithValue }) => {
    try {
        const { data } = await put(REGISTRATION_SETTINGS, registrationSettingsBody(getState().registrationSettings.draft));
        return data;
    } catch (err) {
        return rejectWithValue(errorInfo(err));
    }
});
