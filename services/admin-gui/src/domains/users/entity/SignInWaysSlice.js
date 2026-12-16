import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openSignInWays, saveSignInWays } from '../control/SignInWaysRequests.js';

/** The card "ways to sign in" on the people page: the draft of the two switches, what saving said (text key), error: errorInfo. */
const initialState = { loading: true, draft: null, saving: false, message: null, error: null };

const signInWaysSlice = createSlice({
    name: 'signInWays',
    initialState,
    reducers: {
        /** One switch changed: payload { way: 'password' | 'oidc', allowed }. */
        signInWayToggled: (state, { payload: { way, allowed } }) => {
            state.draft[way] = allowed;
            state.message = null;
            state.error = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openSignInWays.pending, () => initialState)
            .addCase(openSignInWays.fulfilled, (state, { payload }) => {
                state.loading = false;
                state.draft = { password: payload.password, oidc: payload.oidc };
            })
            .addCase(openSignInWays.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(saveSignInWays.pending, (state) => {
                state.saving = true;
                state.message = null;
                state.error = null;
            })
            .addCase(saveSignInWays.fulfilled, (state, { payload }) => {
                state.saving = false;
                state.draft = { password: payload.password, oidc: payload.oidc };
                state.message = 'users.signInWays.saved';
            })
            .addCase(saveSignInWays.rejected, (state, { payload }) => {
                state.saving = false;
                state.error = payload;
            });
    },
});

/** Whether the switch for the login is shown: only while a login is set up (here or by the installation). */
export const showsOidcSwitch = (oidcSettings) => Boolean(oidcSettings?.saved) && oidcSettings.saved.source !== 'none';

export const { signInWayToggled } = signInWaysSlice.actions;
export default signInWaysSlice.reducer;
