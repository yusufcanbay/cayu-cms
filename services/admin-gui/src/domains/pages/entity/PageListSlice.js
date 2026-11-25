import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openPageList, runPageAction } from '../control/PagesRequests.js';
import { applyChosenTemplate, launchWebsite } from '../control/SiteTemplateRequests.js';

/**
 * The page list: loading, only the pages not online (from the address), message { key, values }, error: errorInfo.
 * The pages themselves are in the pages slice, the website and the start page in the site slice.
 */
const initialState = { loading: true, notOnlineOnly: false, message: null, error: null };

const pageListSlice = createSlice({
    name: 'pageList',
    initialState,
    reducers: {
        filterChosen: (state, { payload: notOnlineOnly }) => {
            state.notOnlineOnly = notOnlineOnly;
        },
        /** Something done elsewhere on the page (a new page, a template applied, the website online) says what happened. */
        pageListSaid: (state, { payload }) => {
            state.message = payload;
            state.error = null;
        },
    },
    extraReducers: (builder) => {
        builder
            .addCase(openPageList.pending, (state) => {
                state.error = null;
            })
            .addCase(openPageList.fulfilled, (state) => {
                state.loading = false;
            })
            .addCase(openPageList.rejected, (state, { payload }) => {
                state.loading = false;
                state.error = payload;
            })
            .addCase(runPageAction.pending, (state) => {
                state.message = null;
                state.error = null;
            })
            .addCase(runPageAction.fulfilled, (state, { payload }) => {
                state.message = payload;
            })
            .addCase(runPageAction.rejected, (state, { payload }) => {
                state.error = payload;
            })
            .addCase(applyChosenTemplate.fulfilled, (state) => {
                state.message = { key: 'siteTemplates.done', values: {} };
            })
            .addCase(launchWebsite.fulfilled, (state, { payload }) => {
                state.message = { key: 'siteLaunch.launched', values: { count: payload.published } };
            });
    },
});

export const { filterChosen, pageListSaid } = pageListSlice.actions;
export default pageListSlice.reducer;
