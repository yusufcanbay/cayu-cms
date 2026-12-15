import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openPasskeyOnly, savePasskeyOnly } from '../control/PasskeyOnlyRequests.js';

/** The card "sign in only with a passkey" on the people page: the draft of the switch, what saving said (text key), error: errorInfo. */
const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

const passkeyOnlySlice = createSlice({
    name: 'passkeyOnly',
    initialState,
    reducers: {
        passkeyOnlyToggled: (state, { payload: enabled }) => {
            state.draft.enabled = enabled;
            state.message = null;
            state.error = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openPasskeyOnly.pending, () => initialState)
            .addCase(openPasskeyOnly.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = { enabled: payload.enabled };
            })
            .addCase(openPasskeyOnly.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(savePasskeyOnly.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(savePasskeyOnly.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.draft = { enabled: payload.enabled };
                state.message = passkeyOnlyMessage(payload.enabled);
            })
            .addCase(savePasskeyOnly.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

/** What saving says: only passkeys now, or password + code again. */
export const passkeyOnlyMessage = (enabled) => (enabled ? 'users.passkeyOnly.savedOn' : 'users.passkeyOnly.savedOff');

export const { passkeyOnlyToggled } = passkeyOnlySlice.actions;
export default passkeyOnlySlice.reducer;
