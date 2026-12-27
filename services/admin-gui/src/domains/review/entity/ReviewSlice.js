import { createSlice } from '../../../libs/redux-toolkit.esm.js';
import { loadPageReview, loadReviewOverview, rejectPage, submitPage } from '../control/ReviewRequests.js';

/** Most characters of the reason for not publishing (the server's limit, ReviewService). */
export const REASON_MAX = 500;

/**
 * The four-eyes principle (ticket #8) as the editor and the page list see it:
 * page: the review state of the page open in the editor ({ enabled, mayPublish, reviewer, waiting, rejected }) or null;
 * overview: { enabled, reviewer, waiting: [pageId] } for the page list, or null; rejecting: the open dialog of the reason
 * ({ reason, saving }) or null; message: text key; error: errorInfo. pageId: the page the state is about; pageRequest, overviewRequest:
 * the newest requests — an older answer (another page opened meanwhile) is dropped.
 */
const initialState = { page: null, overview: null, rejecting: null, message: null, error: null, pageId: null, pageRequest: null, overviewRequest: null };

function pageLoaded(state, { payload: review }) {
    state.page = review;
    state.error = null;
}

function failed(state, { payload }) {
    state.error = payload;
}

/** The answer is about the page open now — not about one left meanwhile. */
const isAbout = (state, { meta }) => meta.arg === state.pageId;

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
            .addCase(loadPageReview.pending, (state, { meta }) => {
                Object.assign(state, { page: null, rejecting: null, message: null, error: null, pageId: meta.arg, pageRequest: meta.requestId });
            })
            .addCase(loadPageReview.fulfilled, (state, action) => {
                if (action.meta.requestId === state.pageRequest) {
                    pageLoaded(state, action);
                }
            })
            .addCase(loadPageReview.rejected, (state, action) => {
                if (action.meta.requestId === state.pageRequest) {
                    failed(state, action);
                }
            })
            .addCase(loadReviewOverview.pending, (state, { meta }) => {
                state.overviewRequest = meta.requestId;
            })
            .addCase(loadReviewOverview.fulfilled, (state, { payload: overview, meta }) => {
                if (meta.requestId === state.overviewRequest) {
                    state.overview = overview;
                }
            })
            // without the overview the list simply shows no badges
            .addCase(loadReviewOverview.rejected, (state, { meta }) => {
                if (meta.requestId === state.overviewRequest) {
                    state.overview = null;
                }
            })
            .addCase(submitPage.fulfilled, (state, action) => {
                if (isAbout(state, action)) {
                    pageLoaded(state, action);
                }
            })
            .addCase(submitPage.rejected, failed)
            .addCase(rejectPage.pending, (state) => {
                state.rejecting.saving = true;
                state.error = null;
            })
            .addCase(rejectPage.fulfilled, (state, action) => {
                if (!isAbout(state, action)) {
                    return;
                }
                pageLoaded(state, action);
                state.rejecting = null;
                state.message = 'review.rejectedDone';
            })
            .addCase(rejectPage.rejected, (state, action) => {
                // another page opened meanwhile: the dialog is gone, the error is said all the same
                if (state.rejecting) {
                    state.rejecting.saving = false;
                }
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
