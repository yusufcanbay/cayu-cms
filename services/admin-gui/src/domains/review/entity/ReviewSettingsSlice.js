import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openReviewSettings, saveReviewSettings } from '../control/ReviewRequests.js';

/** The card of the four-eyes principle in the settings: the draft of the switch, what saving said (text key), error: errorInfo. */
const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

const reviewSettingsSlice = createSlice({
    name: 'reviewSettings',
    initialState,
    reducers: {
        reviewSwitchToggled: (state, { payload: enabled }) => {
            state.draft.enabled = enabled;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openReviewSettings.pending, () => initialState)
            .addCase(openReviewSettings.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = { enabled: payload.enabled };
            })
            .addCase(openReviewSettings.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveReviewSettings.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveReviewSettings.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.draft = { enabled: payload.enabled };
                state.message = savedMessage(payload.enabled);
            })
            .addCase(saveReviewSettings.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

/** What saving says: the switch on or off now. */
export const savedMessage = (enabled) => (enabled ? 'settings.review.savedOn' : 'settings.review.savedOff');

export const { reviewSwitchToggled } = reviewSettingsSlice.actions;
export default reviewSettingsSlice.reducer;
