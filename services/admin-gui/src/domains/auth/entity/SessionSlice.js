import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { saveSignInWays } from '../../users/control/SignInWaysRequests.js';

/**
 * The signed-in person (from /api/auth/me) and what the server says before sign-in (/api/auth/status): its name for
 * the admin, the days an invitation holds, whether password + code is offered (off: only passkeys); the area of the person (whole website, or areaPages = the tops and pages = all pages in them). Read through shared/session.js.
 */
const sessionSlice = createSlice({
    name: 'session',
    initialState: { me: null, area: { whole: true, areaPages: [], pages: [] }, status: { productName: 'CaYu CMS', inviteDays: 7, passwordSignIn: true } },
    reducers: {
        signedIn: (state, { payload: me }) => {
            state.me = me;
        },
        /** The area of the person (ticket #34); nothing loaded: the whole website. */
        areaLoaded: (state, { payload: area }) => {
            if (area) {
                state.area = area;
            }
        },
        statusLoaded: (state, { payload: found }) => {
            Object.assign(state.status, found);
        },
    },
    extraReducers: (builder) => {
        // the ways saved here: the admin hides or offers password + code right away, without reloading (the login's buttons follow on the next load)
        builder.addCase(saveSignInWays.fulfilled, (state, { payload }) => {
            state.status.passwordSignIn = payload.password;
        });
    },
});

export const { areaLoaded, signedIn, statusLoaded } = sessionSlice.actions;
export default sessionSlice.reducer;
