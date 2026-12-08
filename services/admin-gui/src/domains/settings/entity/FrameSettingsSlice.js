import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openFrameSettings, saveFrameSettings } from '../control/FrameRequests.js';

/** The card of the frame for other programs in the settings: the draft of the switch, what saving said (text key), error: errorInfo. */
const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

const frameSettingsSlice = createSlice({
    name: 'frameSettings',
    initialState,
    reducers: {
        frameSwitchToggled: (state, { payload: enabled }) => {
            state.draft.enabled = enabled;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openFrameSettings.pending, () => initialState)
            .addCase(openFrameSettings.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = { enabled: payload.enabled };
            })
            .addCase(openFrameSettings.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveFrameSettings.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveFrameSettings.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.draft = { enabled: payload.enabled };
                state.message = frameSavedMessage(payload.enabled);
            })
            .addCase(saveFrameSettings.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

/** What saving says: the frame written now, or not. */
export const frameSavedMessage = (enabled) => (enabled ? 'settings.frame.savedOn' : 'settings.frame.savedOff');

export const { frameSwitchToggled } = frameSettingsSlice.actions;
export default frameSettingsSlice.reducer;
