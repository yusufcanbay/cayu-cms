import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openAiSettings, saveAiDraft } from '../control/AccessibilityRequests.js';
import { aiDraft, withProvider } from './AiPresets.js';

/**
 * The card of the AI check: the draft (never the key itself: the server does not send it), the key typed (emptied after
 * saving), saved: just saved, error: errorInfo.
 */
const initialState = { loading: true, draft: null, apiKey: '', saving: false, saved: false, error: null };

const aiSettingsSlice = createSlice({
    name: 'aiSettings',
    initialState,
    reducers: {
        /** Switched on or off, address, model or images changed. */
        aiChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
            state.saved = false;
        },
        providerChosen: (state, { payload: provider }) => {
            state.draft = withProvider(state.draft, provider);
            state.saved = false;
        },
        keyTyped: (state, { payload }) => {
            state.apiKey = payload;
            state.saved = false;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openAiSettings.pending, () => initialState)
            .addCase(openAiSettings.fulfilled, (state, { payload }) => {
                Object.assign(state, { loading: false, draft: aiDraft(payload) });
            })
            .addCase(openAiSettings.rejected, (state, { payload }) => {
                Object.assign(state, { loading: false, error: payload });
            })
            .addCase(saveAiDraft.pending, (state) => {
                Object.assign(state, { saving: true, error: null, saved: false });
            })
            .addCase(saveAiDraft.fulfilled, (state, { payload }) => {
                Object.assign(state, { saving: false, saved: true, apiKey: '', draft: aiDraft(payload) });
            })
            .addCase(saveAiDraft.rejected, (state, { payload }) => {
                Object.assign(state, { saving: false, error: payload });
            });
    },
});

export const { aiChanged, providerChosen, keyTyped } = aiSettingsSlice.actions;
export default aiSettingsSlice.reducer;
