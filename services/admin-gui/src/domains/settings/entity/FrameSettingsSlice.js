import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openFrameSettings, saveFrameSettings } from '../control/FrameRequests.js';

/** The card of the frame for other programs in the settings: the draft of the switch and the legal pages (LEGAL_KINDS, page id or ''), what saving said (text key), error: errorInfo. */
/** The legal texts another program takes from the website (assets/legal-<lang>.json), in this order. */
export const LEGAL_KINDS = ['terms', 'withdrawal', 'privacy'];

/** The draft from what the server says: no page is ''. */
export const frameDraft = (payload) => ({ enabled: payload.enabled, ...Object.fromEntries(LEGAL_KINDS.map(kind => [kind, payload[kind] ?? ''])) });

/** What the server takes: no page is null. */
export const frameBody = (draft) => ({ enabled: draft.enabled, ...Object.fromEntries(LEGAL_KINDS.map(kind => [kind, draft[kind] || null])) });

const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

const frameSettingsSlice = createSlice({
    name: 'frameSettings',
    initialState,
    reducers: {
        frameSwitchToggled: (state, { payload: enabled }) => {
            state.draft.enabled = enabled;
        },
        legalPageChosen: (state, { payload: { kind, page } }) => {
            state.draft[kind] = page;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openFrameSettings.pending, () => initialState)
            .addCase(openFrameSettings.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = frameDraft(payload);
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
                state.draft = frameDraft(payload);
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

export const { frameSwitchToggled, legalPageChosen } = frameSettingsSlice.actions;
export default frameSettingsSlice.reducer;
