import { createSlice } from '../../../libs/redux-toolkit.esm.js';

/**
 * The check of every page with the own CSS (ticket #20) on the accessibility page, in the browser (axe-core): where it is (CSS_SITE_CHECK), how many pages
 * are done of how many, and the pages where the CSS adds problems ({ pageId, view, title, slug, problems } — shared/utils/axeProblems.js newProblems).
 */
export const CSS_SITE_CHECK = { IDLE: 'idle', RUNNING: 'running', DONE: 'done', FAILED: 'failed' };

const initialState = { state: CSS_SITE_CHECK.IDLE, done: 0, total: 0, results: [] };

const cssSiteCheckSlice = createSlice({
    name: 'cssSiteCheck',
    initialState,
    reducers: {
        cssSiteCheckStarted: (_, { payload: total }) => ({ ...initialState, state: CSS_SITE_CHECK.RUNNING, total }),
        /** One page checked: counted, kept only when the CSS adds problems there. */
        cssPageChecked: (state, { payload: { page, problems } }) => {
            state.done += 1;
            if (problems.length > 0) {
                state.results.push({ pageId: page.pageId, view: page.view, title: page.title, slug: page.slug, problems });
            }
        },
        cssSiteCheckFinished: (state) => {
            state.state = CSS_SITE_CHECK.DONE;
        },
        cssSiteCheckFailed: (state) => {
            state.state = CSS_SITE_CHECK.FAILED;
        },
    },
});

/** How many problems the CSS adds on all pages together. */
export const problemCount = (results) => results.reduce((sum, page) => sum + page.problems.length, 0);

export const { cssSiteCheckStarted, cssPageChecked, cssSiteCheckFinished, cssSiteCheckFailed } = cssSiteCheckSlice.actions;
export default cssSiteCheckSlice.reducer;
