import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import reducer, { REASON_MAX, handsIn, isWaiting, mayReject, mayChangeLive, ownChangeWaits, reasonTyped, reasonValid, rejectClosed, rejectOpened,
    waitingForMe } from '../../../src/domains/review/entity/ReviewSlice.js';
import settingsReducer, { reviewSwitchToggled, savedMessage } from '../../../src/domains/review/entity/ReviewSettingsSlice.js';
import { loadPageReview, loadReviewOverview, openReviewSettings, rejectPage, saveReviewSettings, submitPage }
    from '../../../src/domains/review/control/ReviewRequests.js';

const WAITING = { by: 'Ben', at: '2026-12-08T10:00:00Z' };
/** A reviewer looks at Ben's waiting change. */
const TO_REVIEW = { enabled: true, mayPublish: true, reviewer: true, waiting: WAITING, rejected: null };
/** Ben of the editorial team, without "darf freigeben". */
const EDITOR = { enabled: true, mayPublish: false, reviewer: false, waiting: null, rejected: null };
const OFF = { enabled: false, mayPublish: true, reviewer: false, waiting: null, rejected: null };

describe('review rules', () => {
    it('handsInOnlyWhenOnAndNotAllowedToPublish', () => {
        expect(handsIn(EDITOR)).toBe(true);
        expect(handsIn(TO_REVIEW)).toBe(false);
        expect(handsIn(OFF)).toBe(false);
        expect(handsIn(null)).toBe(false);
    });

    it('rejectsOnlyTheChangeOfOthersWhileItWaits', () => {
        expect(mayReject(TO_REVIEW)).toBe(true);
        expect(mayReject({ ...TO_REVIEW, waiting: null })).toBe(false);
        expect(mayReject({ ...TO_REVIEW, mayPublish: false })).toBe(false);
        expect(mayReject(EDITOR)).toBe(false);
    });

    it('tellsAReviewerTheirOwnChangeWaitsForAnother', () => {
        expect(ownChangeWaits({ ...TO_REVIEW, mayPublish: false })).toBe(true);
        expect(ownChangeWaits(TO_REVIEW)).toBe(false);
        expect(ownChangeWaits({ ...EDITOR, waiting: WAITING })).toBe(false);
    });

    it('leavesTheWebsiteToReviewersWhenOn', () => {
        expect(mayChangeLive(EDITOR)).toBe(false);
        expect(mayChangeLive(TO_REVIEW)).toBe(true);
        expect(mayChangeLive(OFF)).toBe(true);
        expect(mayChangeLive(null)).toBe(true);
    });

    it('countsWaitingPagesOnlyForReviewers', () => {
        const overview = { enabled: true, reviewer: true, waiting: ['p1', 'p2'] };
        expect(waitingForMe(overview)).toBe(overview.waiting.length);
        expect(waitingForMe({ ...overview, reviewer: false })).toBe(0);
        expect(waitingForMe({ ...overview, enabled: false })).toBe(0);
        expect(waitingForMe(null)).toBe(0);
        expect(isWaiting(overview, 'p1')).toBe(true);
        expect(isWaiting(overview, 'p3')).toBe(false);
        expect(isWaiting(null, 'p1')).toBe(false);
    });

    it('acceptsAReasonUpToTheLimit', () => {
        expect(reasonValid('Bitte Bild tauschen')).toBe(true);
        expect(reasonValid('x'.repeat(REASON_MAX))).toBe(true);
        // only spaces: nothing to read for the person
        expect(reasonValid('   ')).toBe(false);
        // one more than the server takes
        expect(reasonValid('x'.repeat(REASON_MAX + 1))).toBe(false);
    });
});

/** The page p1 open in the editor, with this review state. */
const opened = (review) => reducer(reducer(undefined, loadPageReview.pending('r1', 'p1')), loadPageReview.fulfilled(review, 'r1', 'p1'));

describe('ReviewSlice', () => {
    it('dropsTheAnswerAboutThePageLeft', () => {
        // p1 asked for, then p2 opened; p1 is answered last
        let state = reducer(opened(TO_REVIEW), loadPageReview.pending('late', 'p1'));
        state = reducer(state, loadPageReview.pending('r2', 'p2'));
        state = reducer(state, loadPageReview.fulfilled(EDITOR, 'r2', 'p2'));
        state = reducer(state, loadPageReview.fulfilled(TO_REVIEW, 'late', 'p1'));
        expect(state.page).toEqual(EDITOR);
        state = reducer(state, loadPageReview.rejected(null, 'late', 'p1', { code: 'errors.load' }));
        expect(state.error).toBeNull();
        state = reducer(state, submitPage.fulfilled({ ...EDITOR, waiting: WAITING }, 's1', 'p1'));
        expect(state.page).toEqual(EDITOR);
    });

    it('saysAFailedRejectionAlsoAfterThePageWasLeft', () => {
        let state = reducer(opened(TO_REVIEW), rejectOpened());
        state = reducer(state, rejectPage.pending('j1', 'p1'));
        state = reducer(state, loadPageReview.pending('r2', 'p2'));
        state = reducer(state, rejectPage.rejected(null, 'j1', 'p1', { code: 'review.notWaiting' }));
        expect(state.rejecting).toBeNull();
        expect(state.error.code).toBe('review.notWaiting');
    });

    it('forgetsThePageBeforeWhenLoading', () => {
        let state = opened(TO_REVIEW);
        state = reducer(state, rejectOpened());
        state = reducer(state, loadPageReview.pending('r2', 'p2'));
        expect(state.page).toBeNull();
        expect(state.rejecting).toBeNull();
    });

    it('keepsTheStateAfterHandingIn', () => {
        const state = reducer(opened(EDITOR), submitPage.fulfilled({ ...EDITOR, waiting: WAITING }, 's1', 'p1'));
        expect(state.page.waiting).toEqual(WAITING);
    });

    it('closesTheDialogAfterRejecting', () => {
        let state = opened(TO_REVIEW);
        state = reducer(state, rejectOpened());
        state = reducer(state, reasonTyped('Tippfehler'));
        expect(state.rejecting.reason).toBe('Tippfehler');
        state = reducer(state, rejectPage.pending('j1', 'p1'));
        expect(state.rejecting.saving).toBe(true);
        const rejected = { ...TO_REVIEW, waiting: null, rejected: { by: 'Ada', at: WAITING.at, reason: 'Tippfehler' } };
        state = reducer(state, rejectPage.fulfilled(rejected, 'j1', 'p1'));
        expect(state.rejecting).toBeNull();
        expect(state.page.rejected.reason).toBe('Tippfehler');
        expect(state.message).toBe('review.rejectedDone');
    });

    it('keepsTheDialogOpenWhenRejectingFails', () => {
        let state = reducer(undefined, rejectOpened());
        state = reducer(state, rejectPage.pending('j1', 'p1'));
        state = reducer(state, rejectPage.rejected(null, 'j1', 'p1', { code: 'review.notWaiting' }));
        expect(state.rejecting.saving).toBe(false);
        expect(state.error.code).toBe('review.notWaiting');
        expect(reducer(state, rejectClosed()).rejecting).toBeNull();
    });

    it('showsNoBadgesWithoutTheOverview', () => {
        let state = reducer(undefined, loadReviewOverview.pending('o1'));
        state = reducer(state, loadReviewOverview.fulfilled({ enabled: true, reviewer: true, waiting: ['p1'] }, 'o1'));
        expect(state.overview.waiting).toEqual(['p1']);
        state = reducer(state, loadReviewOverview.pending('o2'));
        state = reducer(state, loadReviewOverview.rejected(null, 'o2'));
        expect(state.overview).toBeNull();
    });
});

describe('ReviewSettingsSlice', () => {
    it('savesTheSwitchFromTheDraft', () => {
        let state = settingsReducer(undefined, openReviewSettings.fulfilled({ enabled: false }, 'o1'));
        expect(state.loading).toBe(false);
        state = settingsReducer(state, reviewSwitchToggled(true));
        expect(state.draft.enabled).toBe(true);
        state = settingsReducer(state, saveReviewSettings.pending('s1'));
        expect(state.saving).toBe(true);
        state = settingsReducer(state, saveReviewSettings.fulfilled({ enabled: true }, 's1'));
        expect(state.saving).toBe(false);
        expect(state.message).toBe(savedMessage(true));
    });

    it('saysWhetherTheSwitchIsOnOrOff', () => {
        expect(savedMessage(true)).toBe('settings.review.savedOn');
        expect(savedMessage(false)).toBe('settings.review.savedOff');
    });
});

describe('FrameSettingsSlice', () => {
    it('keepsTheSwitchAndSaysWhatSavingDid', async () => {
        const { default: frameReducer, frameSwitchToggled, frameSavedMessage } = await import('../../../src/domains/settings/entity/FrameSettingsSlice.js');
        const { openFrameSettings, saveFrameSettings } = await import('../../../src/domains/settings/control/FrameRequests.js');
        let state = frameReducer(undefined, openFrameSettings.fulfilled({ enabled: false }, 'f1'));
        expect(state.draft).toEqual({ enabled: false, terms: '', withdrawal: '', privacy: '' });
        state = frameReducer(state, frameSwitchToggled(true));
        expect(state.draft.enabled).toBe(true);
        state = frameReducer(state, saveFrameSettings.fulfilled({ enabled: true }, 'f2'));
        expect(state.message).toBe('settings.frame.savedOn');
        expect(frameSavedMessage(false)).toBe('settings.frame.savedOff');
        expect(frameReducer(state, saveFrameSettings.rejected(null, 'f3', undefined, { code: 'x' })).error).toEqual({ code: 'x' });
    });

    it('choosesTheLegalPages', async () => {
        const { default: frameReducer, frameBody, legalPageChosen } = await import('../../../src/domains/settings/entity/FrameSettingsSlice.js');
        const { openFrameSettings } = await import('../../../src/domains/settings/control/FrameRequests.js');
        let state = frameReducer(undefined, openFrameSettings.fulfilled({ enabled: true, terms: 'p1', withdrawal: null }, 'f1'));
        state = frameReducer(state, legalPageChosen({ kind: 'privacy', page: 'p2' }));
        // no page: empty in the draft, null for the server
        expect(frameBody(state.draft)).toEqual({ enabled: true, terms: 'p1', withdrawal: null, privacy: 'p2' });
    });
});
