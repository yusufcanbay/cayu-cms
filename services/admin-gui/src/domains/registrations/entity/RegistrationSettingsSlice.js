import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openRegistrationSettings, saveRegistrationSettings } from '../control/RegistrationSettingsRequests.js';

/** The draft from what the server says: no address and no page are '' (the fields show nothing). */
export const registrationSettingsDraft = (payload) => ({ keepDays: String(payload.keepDays), notifyEmail: payload.notifyEmail ?? '',
    adminsOnly: payload.adminsOnly, privacyPage: payload.privacyPage ?? '' });

/** What the server takes: the days as a number, no address and no page are null. */
export const registrationSettingsBody = (draft) => ({ keepDays: Number(draft.keepDays), notifyEmail: draft.notifyEmail.trim() || null,
    adminsOnly: draft.adminsOnly, privacyPage: draft.privacyPage || null });

const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

/** The card of the registration settings: the draft (registrationSettingsDraft), what saving said (text key), error: errorInfo. */
const registrationSettingsSlice = createSlice({
    name: 'registrationSettings',
    initialState,
    reducers: {
        registrationSettingChanged: (state, { payload: { name, value } }) => {
            state.draft[name] = value;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openRegistrationSettings.pending, () => initialState)
            .addCase(openRegistrationSettings.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = registrationSettingsDraft(payload);
            })
            .addCase(openRegistrationSettings.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveRegistrationSettings.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveRegistrationSettings.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.draft = registrationSettingsDraft(payload);
                state.message = 'settings.registration.saved';
            })
            .addCase(saveRegistrationSettings.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

export const { registrationSettingChanged } = registrationSettingsSlice.actions;
export default registrationSettingsSlice.reducer;
