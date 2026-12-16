import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { checkOidc, openOidc, resetOidc, saveOidc } from '../control/OidcSettingsRequests.js';

/**
 * The card "sign in with a login" on the people page (OIDC, #33): as saved, the draft, the secret typed (never the saved one: the server does not
 * send it; emptied after saving), what saving said (text key), error: errorInfo.
 */
const initialState = { loading: true, saved: null, draft: null, secret: '', busy: false, message: null, error: null };

function savedAs(state, saved, message) {
    state.busy = false;
    state.saved = saved;
    state.draft = { ...saved };
    state.secret = '';
    state.message = message;
}

function started(state) {
    state.busy = true;
    state.message = null;
    state.error = null;
}

function failed(state, { payload }) {
    state.busy = false;
    state.error = payload;
}

const oidcSettingsSlice = createSlice({
    name: 'oidcSettings',
    initialState,
    reducers: {
        /** Address, client or name typed. */
        oidcDraftChanged: (state, { payload }) => {
            Object.assign(state.draft, payload);
        },
        oidcSecretTyped: (state, { payload }) => {
            state.secret = payload;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openOidc.pending, () => initialState)
            .addCase(openOidc.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.saved = payload;
                state.draft = { ...payload };
            })
            .addCase(openOidc.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveOidc.pending, started)
            .addCase(saveOidc.fulfilled, (state, { payload }) => savedAs(state, payload, 'users.oidc.saved'))
            .addCase(saveOidc.rejected, failed)
            .addCase(resetOidc.pending, started)
            .addCase(resetOidc.fulfilled, (state, { payload }) => savedAs(state, payload, 'users.oidc.resetDone'))
            .addCase(resetOidc.rejected, failed)
            .addCase(checkOidc.pending, started)
            .addCase(checkOidc.fulfilled, (state) => {
                state.busy = false;
                state.message = 'users.oidc.reachable';
            })
            .addCase(checkOidc.rejected, failed);
    },
});

export const { oidcDraftChanged, oidcSecretTyped } = oidcSettingsSlice.actions;
export default oidcSettingsSlice.reducer;
