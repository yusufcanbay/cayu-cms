import { createSlice } from '../../../libs/redux-toolkit.esm.js';

/**
 * The signed-in person (from /api/auth/me) and what the server says before sign-in (/api/auth/status): its name for
 * the admin, the days an invitation holds. Read through shared/session.js.
 */
const sessionSlice = createSlice({
    name: 'session',
    initialState: { me: null, status: { productName: 'CaYu CMS', inviteDays: 7 } },
    reducers: {
        signedIn: (state, { payload: me }) => {
            state.me = me;
        },
        statusLoaded: (state, { payload: found }) => {
            Object.assign(state.status, found);
        },
    },
});

export const { signedIn, statusLoaded } = sessionSlice.actions;
export default sessionSlice.reducer;
