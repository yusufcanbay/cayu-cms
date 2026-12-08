import { createAsyncThunk } from '../../../libs/redux-toolkit.esm.js';
import { errorInfo, get, post, put } from '../../../shared/services/Action.js';

const REVIEW = '/api/admin/review';

// own file: the slices need these for their extraReducers (one file with the slice's actions would be a cycle, like audit)

/** A request that only says why it failed. */
const request = (type, run, fallbackKey) => createAsyncThunk(type, async (arg, api) => {
    try {
        return await run(arg, api);
    } catch (err) {
        return api.rejectWithValue(errorInfo(err, fallbackKey));
    }
});

/** Whether the four-eyes principle is on, whether the person reviews, and the pages waiting (ticket #8). */
export const loadReviewOverview = request('review/overview', async () => (await get(REVIEW)).data, 'errors.load');

/** The review state of one page: may the person publish it, is it waiting, was it rejected. */
export const loadPageReview = request('review/page', async (pageId) => (await get(`${REVIEW}/pages/${pageId}`)).data, 'errors.load');

/** The page handed in for review instead of published; its new review state comes back. */
export const submitPage = request('review/submit', async (pageId) => (await post(`${REVIEW}/pages/${pageId}/submit`)).data);

/** The waiting page sent back with the reason typed in the dialog; its new review state comes back. */
export const rejectPage = request('review/reject', async (pageId, { getState }) => {
    const { reason } = getState().review.rejecting;
    return (await post(`${REVIEW}/pages/${pageId}/reject`, { reason: reason.trim() })).data;
});

/** Whether the four-eyes principle is on (admins only). */
export const openReviewSettings = request('reviewSettings/open', async () => (await get(`${REVIEW}/settings`)).data, 'errors.load');

/** The switch of the four-eyes principle as in the draft. */
export const saveReviewSettings = request('reviewSettings/save', async (_, { getState }) => {
    const { draft } = getState().reviewSettings;
    return (await put(`${REVIEW}/settings`, { enabled: draft.enabled })).data;
});
