import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { changeSiteVersion, openSiteVersion } from '../control/SiteVersionRequests.js';

/** The new version of the website: version { started, since } (null: not known), busy, error: errorInfo. */
const initialState = { version: null, busy: false, error: null };

const siteVersionSlice = createSlice({
    name: 'siteVersion',
    initialState,
    reducers: {},
    extraReducers: (builder) => {
        builder
            .addCase(openSiteVersion.fulfilled, (state, { payload }) => {
                state.version = payload;
            })
            // nothing shown then: neither the banner nor the start
            .addCase(openSiteVersion.rejected, (state) => {
                state.version = null;
            })
            .addCase(changeSiteVersion.pending, (state) => {
                Object.assign(state, { busy: true, error: null });
            })
            // stays busy: the admin starts again with the other website
            .addCase(changeSiteVersion.fulfilled, () => {})
            .addCase(changeSiteVersion.rejected, (state, { payload }) => {
                Object.assign(state, { busy: false, error: payload });
            });
    },
});

export default siteVersionSlice.reducer;
