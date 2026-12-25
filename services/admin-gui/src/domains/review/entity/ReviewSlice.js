import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadPageReview, loadReviewOverview, rejectPage, submitPage } from '../control/ReviewRequests.js';

/** Most characters of the reason for not publishing (the server's limit, ReviewService). */
export const REASON_MAX = 500;

/**
 * The four-eyes principle (ticket #8) as the editor and the page list see it:
 * page: the review state of the page open in the editor ({ enabled, mayPublish, reviewer, waiting, rejected }) or null;
 * overview: { enabled, reviewer, waiting: [pageId] } for the page list, or null; rejecting: the open dialog of the reason
 * ({ reason, saving }) or null; message: text key; error: errorInfo.
 */
const initialState = { page: null, overview: null, rejecting: null, message: null, error: null };

function pageLoaded(state, { payload: review }) {
    state.page = review;
    state.error = null;
}

function failed(state, { payload }) {
    state.error = payload;
}

const reviewSlice = createSlice({
    name: 'review',
    initialState,
    reducers: {
        /** "Ablehnen" clicked: the dialog asks for the reason. */
        rejectOpened: (state) => {
            state.rejecting = { reason: '', saving: false };
            state.error = null;
        },
        reasonTyped: (state, { payload }) => {
            state.rejecting.reason = payload;
        },
        rejectClosed: (state) => {
            // the reason why it did not work belongs to the dialog
            Object.assign(state, { rejecting: null, error: null });
        },
    },
    extraReducers: (builder) => {
        builder
            // another page opened: nothing of the one before stays
            .addCase(loadPageReview.pending, (state) => {
                state.page = null;
                state.rejecting = null;
                state.message = null;
                state.error = null;
            })
            .addCase(loadPageReview.fulfilled, pageLoaded)
            .addCase(loadPageReview.rejected, failed)
            .addCase(loadReviewOverview.fulfilled, (state, { payload: overview }) => {
                state.overview = overview;
            })
            // without the overview the list simply shows no badges
            .addCase(loadReviewOverview.rejected, (state) => {
                state.overview = null;
            })
            .addCase(submitPage.fulfilled, pageLoaded)
            .addCase(submitPage.rejected, failed)
            .addCase(rejectPage.pending, (state) => {
                state.rejecting.saving = true;
                state.error = null;
            })
            .addCase(rejectPage.fulfilled, (state, action) => {
                pageLoaded(state, action);
                state.rejecting = null;
                state.message = 'review.rejectedDone';
            })
            .addCase(rejectPage.rejected, (state, action) => {
                state.rejecting.saving = false;
                failed(state, action);
            });
    },
});

export const { reasonTyped, rejectClosed, rejectOpened } = reviewSlice.actions;
export default reviewSlice.reducer;

/** The person hands the page in instead of publishing it: the switch is on and they may not publish it themselves. */
export const handsIn = (review) => Boolean(review?.enabled) && !review.mayPublish;

/** A reviewer may send a waiting page back — not their own change (that one another person reviews). */
export const mayReject = (review) => Boolean(review?.reviewer && review.waiting && review.mayPublish);

/** A reviewer looks at their own waiting change: another person has to review it. */
export const ownChangeWaits = (review) => Boolean(review?.reviewer && review.waiting) && !review.mayPublish;

/**
 * What the website shows is changed only by reviewers while the switch is on: publish, take offline, delete a published page (the server
 * refuses it to others anyway). A reviewer's own change waits for another person — that only the server knows, and says.
 */
export const mayChangeLive = (review) => !review?.enabled || Boolean(review.reviewer);

/** Whether a page of the list waits for review. */
export const isWaiting = (overview, pageId) => Boolean(overview?.waiting.includes(pageId));

/** How many pages a reviewer should look at — 0 when the switch is off or the person does not review. */
export function waitingForMe(overview) {
    if (!overview?.enabled || !overview.reviewer) {
        return 0;
    }
    return overview.waiting.length;
}

/** The reason may be sent: something typed, not longer than the server allows. */
export function reasonValid(reason) {
    const length = reason.trim().length;
    return length > 0 && length <= REASON_MAX;
}
