import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { launchWebsite, openLaunch } from '../control/SiteTemplateRequests.js';

/** A website from a template not online yet: status { pending, legal } (null: nothing to launch), busy, error: errorInfo. */
const initialState = { status: null, busy: false, error: null };

const siteLaunchSlice = createSlice({
    name: 'siteLaunch',
    initialState,
    reducers: {},
    extraReducers: (builder) => {
        builder
            .addCase(openLaunch.fulfilled, (state, { payload }) => {
                state.status = payload;
            })
            // no box then: the website is put online page by page as before
            .addCase(openLaunch.rejected, (state) => {
                state.status = null;
            })
            .addCase(launchWebsite.pending, (state) => {
                Object.assign(state, { busy: true, error: null });
            })
            .addCase(launchWebsite.fulfilled, (state) => {
                Object.assign(state, { busy: false, status: null });
            })
            .addCase(launchWebsite.rejected, (state, { payload }) => {
                Object.assign(state, { busy: false, error: payload });
            });
    },
});

export default siteLaunchSlice.reducer;
