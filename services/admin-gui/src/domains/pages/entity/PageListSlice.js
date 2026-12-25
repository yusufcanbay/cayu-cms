import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { openPageList, runPageAction } from '../control/PagesRequests.js';
import { applyChosenTemplate, launchWebsite } from '../control/SiteTemplateRequests.js';

/**
 * The page list: loading, running: a button of a row is at work, notOnlineOnly: only the pages not online (from the address),
 * message { key, values }, error: errorInfo, request: the list asked for last — only its answer counts.
 * The pages themselves are in the pages slice, the website and the start page in the site slice.
 */
const initialState = { loading: true, running: false, notOnlineOnly: false, message: null, error: null, request: null };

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
            .addCase(openPageList.pending, (state, { meta }) => {
                Object.assign(state, { error: null, request: meta.requestId });
            })
            .addCase(openPageList.fulfilled, (state, { meta }) => {
                if (meta.requestId === state.request) {
                    state.loading = false;
                }
            })
            .addCase(openPageList.rejected, (state, { payload, meta }) => {
                if (meta.requestId === state.request) {
                    Object.assign(state, { loading: false, error: payload });
                }
            })
            .addCase(runPageAction.pending, (state) => {
                state.running = true;
                state.message = null;
                state.error = null;
            })
            .addCase(runPageAction.fulfilled, (state, { payload }) => {
                state.running = false;
                state.message = payload;
            })
            .addCase(runPageAction.rejected, (state, { payload }) => {
                state.running = false;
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
