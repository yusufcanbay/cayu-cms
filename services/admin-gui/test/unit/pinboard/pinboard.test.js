import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { DAYS_SHOWN, dayLabel, draftOf, emptyDraft, isOver, splitByToday, suggestedUntil, textsRequired, titleOf, toRequest }
    from '../../../src/domains/pinboard/entity/PinboardModel.js';
import reducer, { draftChanged, draftTextChanged, noteDialogClosed, noteDialogOpened, pinboardPageOpened }
    from '../../../src/domains/pinboard/entity/PinboardSlice.js';
import { loadNotes, removeNote, saveNote } from '../../../src/domains/pinboard/control/PinboardRequests.js';

const VIEWS = ['de', 'en'];
/** 29 December 2026 in the time of the browser (months count from 0) — four weeks later is in the next year. */
const NOW = new Date(2026, 11, 29);
const TODAY = '2026-12-29';
const YESTERDAY = '2026-12-28';
const IN_FOUR_WEEKS = '2027-01-26';
const NOTES = '/api/admin/pinboard-notes';

const FOUND = { id: 'n1', visibleUntil: TODAY, texts: { de: { title: 'Pullover gefunden', text: 'Blau, Größe 128.' } }, imageId: 'm1', link: null,
    status: 'PUBLISHED', postedAt: '2026-12-01T08:00:00Z' };
const OLD = { ...FOUND, id: 'n0', visibleUntil: YESTERDAY, texts: { en: { title: 'Helpers wanted', text: 'For the fair.' } }, imageId: null };

describe('PinboardModel', () => {
    it('suggestsFourWeeksAcrossTheTurnOfTheYear', () => {
        expect(DAYS_SHOWN).toBe(28);
        expect(suggestedUntil(NOW)).toBe(IN_FOUR_WEEKS);
        expect(emptyDraft(VIEWS, NOW)).toEqual({ id: null, visibleUntil: IN_FOUR_WEEKS, imageId: null, link: null, status: 'DRAFT',
            texts: { de: { title: '', text: '' }, en: { title: '', text: '' } } });
    });

    it('keepsTheLastDayOfANoteThatHangsAndSuggestsANewOneForOneThatIsOver', () => {
        expect(draftOf(FOUND, VIEWS, NOW)).toMatchObject({ id: 'n1', visibleUntil: TODAY, imageId: 'm1', status: 'PUBLISHED' });
        const again = draftOf(OLD, VIEWS, NOW);
        expect(again.visibleUntil).toBe(IN_FOUR_WEEKS);
        expect(again.texts).toEqual({ de: { title: '', text: '' }, en: { title: 'Helpers wanted', text: 'For the fair.' } });
    });

    it('sendsOnlyTheViewsWithTextsAndNothingOfTheServer', () => {
        const draft = draftOf(FOUND, VIEWS, NOW);
        draft.texts.de.title = '  Pullover  ';
        draft.texts.en = { title: ' ', text: '' };
        expect(toRequest(draft)).toEqual({ visibleUntil: TODAY, texts: { de: { title: 'Pullover', text: 'Blau, Größe 128.' } }, imageId: 'm1', link: null,
            status: 'PUBLISHED' });
        // only half of a view typed: sent, so the server can ask for the other half instead of losing it
        draft.texts.en.title = 'Jumper';
        expect(toRequest(draft).texts.en).toEqual({ title: 'Jumper', text: '' });
    });

    it('asksForTitleAndTextInTheFirstViewAndInEveryOneBegun', () => {
        const draft = emptyDraft(VIEWS, NOW);
        expect(textsRequired(draft, 'de')).toBe(true);
        expect(textsRequired(draft, 'en')).toBe(false);
        draft.texts.en.text = 'Blue';
        expect(textsRequired(draft, 'en')).toBe(true);
    });

    it('countsTheLastDayAsStillHanging', () => {
        expect(isOver(FOUND, TODAY)).toBe(false);
        expect(isOver(OLD, TODAY)).toBe(true);
        expect(splitByToday([FOUND, OLD], TODAY)).toEqual({ current: [FOUND], over: [OLD] });
    });

    it('namesANoteByItsFirstTitleWhereTheViewHasNone', () => {
        expect(titleOf(FOUND, 'de')).toBe('Pullover gefunden');
        expect(titleOf(OLD, 'de')).toBe('Helpers wanted');
        expect(dayLabel(IN_FOUR_WEEKS, 'de')).toBe('26. Januar 2027');
    });
});

describe('PinboardSlice', () => {
    const opened = reducer(undefined, noteDialogOpened({ note: null, views: VIEWS, now: NOW }));

    it('keepsTheDraftAndClosesOnlyOnceItIsSaved', () => {
        let state = reducer(opened, draftChanged({ visibleUntil: '2027-03-01', link: 'page:p1' }));
        state = reducer(state, draftTextChanged({ view: 'de', field: 'title', value: 'Helfer gesucht' }));
        expect(state.dialog.draft).toMatchObject({ visibleUntil: '2027-03-01', link: 'page:p1' });
        const refused = reducer(reducer(state, saveNote.pending('s1')), saveNote.rejected(null, 's1', undefined, { code: 'pinboard.untilPast' }));
        expect(refused.dialog).toMatchObject({ saving: false, draft: { texts: { de: { title: 'Helfer gesucht' } } } });
        expect(refused.error.code).toBe('pinboard.untilPast');
        const saved = reducer(refused, saveNote.fulfilled({ title: 'Helfer gesucht' }, 's2'));
        expect(saved).toMatchObject({ dialog: null, error: null, message: { key: 'pinboard.saved', values: { title: 'Helfer gesucht' } } });
        expect(reducer(state, noteDialogClosed()).dialog).toBeNull();
        expect(reducer(saved, pinboardPageOpened()).message).toBeNull();
    });

    it('takesOnlyTheNewestList', () => {
        const asked = reducer(reducer(undefined, loadNotes.pending('l1')), loadNotes.pending('l2'));
        expect(reducer(asked, loadNotes.fulfilled([OLD], 'l1'))).toEqual(asked);
        expect(reducer(asked, loadNotes.rejected(null, 'l1', undefined, { code: 'x' }))).toEqual(asked);
        expect(reducer(asked, loadNotes.fulfilled([FOUND], 'l2'))).toMatchObject({ loading: false, list: [FOUND] });
        expect(reducer(asked, loadNotes.rejected(null, 'l2', undefined, { code: 'area.wholeSiteOnly' }))).toMatchObject({ loading: false,
            error: { code: 'area.wholeSiteOnly' } });
    });
});

describe('PinboardRequests', () => {
    beforeEach(() => {
        vi.clearAllMocks();
        apiGet.mockImplementation((url) => Promise.resolve({ data: url === NOTES ? [FOUND] : [] }));
        post.mockResolvedValue({ data: {} });
        put.mockResolvedValue({ data: {} });
        remove.mockResolvedValue({ data: {} });
    });

    it('makesChangesAndDeletesNotes', async () => {
        store.dispatch(noteDialogOpened({ note: null, views: ['de'], now: NOW }));
        store.dispatch(draftTextChanged({ view: 'de', field: 'title', value: 'Helfer gesucht' }));
        await store.dispatch(saveNote());
        expect(post).toHaveBeenCalledWith(NOTES, expect.objectContaining({ visibleUntil: IN_FOUR_WEEKS, status: 'DRAFT' }));
        store.dispatch(noteDialogOpened({ note: FOUND, views: ['de'], now: NOW }));
        await store.dispatch(saveNote());
        expect(put).toHaveBeenCalledWith(`${NOTES}/n1`, expect.objectContaining({ imageId: 'm1' }));
        await store.dispatch(removeNote({ id: 'n1', title: 'Pullover gefunden' }));
        expect(remove).toHaveBeenCalledWith(`${NOTES}/n1`);
        expect(store.getState().pinboard.message).toEqual({ key: 'pinboard.removed', values: { title: 'Pullover gefunden' } });
    });

    it('keepsTheReasonWhenTheServerRefuses', async () => {
        post.mockRejectedValue({ code: 'pinboard.untilPast' });
        store.dispatch(noteDialogOpened({ note: null, views: ['de'], now: NOW }));
        await store.dispatch(saveNote());
        expect(store.getState().pinboard.error.code).toBe('pinboard.untilPast');
        expect(store.getState().pinboard.dialog.saving).toBe(false);
        remove.mockRejectedValue({ code: 'review.liveReviewersOnly' });
        await store.dispatch(removeNote({ id: 'n1', title: 'x' }));
        expect(store.getState().pinboard.error.code).toBe('review.liveReviewersOnly');
    });
});
