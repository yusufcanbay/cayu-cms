import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));
vi.mock('../../../src/domains/settings/control/SettingsControl.js', () => ({ loadSite: vi.fn(() => Promise.resolve({})) }));

import { get as apiGet, post, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { categoryName, draftOf, emptyDraft, isPast, splitByToday, titleOf, todayOf, toggled, toRequest, whenLabel } from '../../../src/domains/events/entity/EventModel.js';
import reducer, { choosableCategories, draftCategoryToggled, draftChanged, draftTextChanged, eventDialogClosed, eventDialogOpened }
    from '../../../src/domains/events/entity/EventsSlice.js';
import { createCategory, loadEvents, removeCategory, removeEvent, renameCategory, saveEvent } from '../../../src/domains/events/control/EventsRequests.js';

const VIEWS = ['de', 'de-x-easy'];
/** A day far ahead, so it is never over in these tests. */
const DAY = '2030-05-04';
/** A day long over. */
const OLD_DAY = '2020-01-10';
const TODAY = '2026-12-08';
/** A registration of 20 places, at most 2 persons each — any sensible values. */
const PLACES = 20;
const PERSONS = 2;

const SPORT = { id: 'c1', names: { de: 'Sport' }, events: 1 };
const PARENTS = { id: 'c2', names: { de: 'Eltern', en: 'Parents' }, events: 0 };
const FEST = { id: 'e1', startDate: DAY, endDate: null, startTime: '18:00:00', endTime: '20:30:00', repeat: null, titles: { de: 'Sportfest' },
    places: { de: 'Turnhalle' }, notes: {}, categories: ['c1'], status: 'PUBLISHED' };
const OLD = { ...FEST, id: 'e0', startDate: OLD_DAY, startTime: null, endTime: null, titles: { en: 'Old fair' } };

describe('EventModel', () => {
    it('makesADraftAndBringsItBackAsTheServerWantsIt', () => {
        const draft = draftOf(FEST, VIEWS);
        expect(draft).toMatchObject({ startTime: '18:00', endTime: '20:30', endDate: '', repeat: '', categories: ['c1'] });
        expect(draft.texts['de-x-easy']).toEqual({ title: '', place: '', note: '' });
        draft.texts.de.note = '  ';
        draft.repeat = 'WEEKLY';
        draft.until = '2030-06-01';
        expect(toRequest(draft)).toEqual({ startDate: DAY, endDate: null, startTime: '18:00', endTime: '20:30', repeat: { every: 'WEEKLY', until: '2030-06-01' },
            registration: null, titles: { de: 'Sportfest' }, places: { de: 'Turnhalle' }, notes: {}, categories: ['c1'], status: 'PUBLISHED' });
        expect(emptyDraft(VIEWS, DAY)).toMatchObject({ id: null, startDate: DAY, status: 'DRAFT', categories: [], registration: false, personsMax: '1' });
    });

    it('sendsAnEndTimeWithoutAStartTimeSoTheServerCanAskForTheStart', () => {
        // dropped here, what was typed would be gone without a word
        const draft = { ...draftOf(FEST, VIEWS), startTime: '' };
        expect(toRequest(draft)).toMatchObject({ startTime: null, endTime: '20:30' });
    });

    it('bringsTheRegistrationToTheDialogAndBack', () => {
        const draft = draftOf({ ...FEST, registration: { places: PLACES, personsMax: PERSONS, daysSelectable: false, waitlist: true, lastDay: null } }, VIEWS);
        expect(draft).toMatchObject({ registration: true, places: String(PLACES), personsMax: String(PERSONS), daysSelectable: false, waitlist: true, lastDay: '' });
        draft.lastDay = DAY;
        expect(toRequest(draft).registration).toEqual({ places: PLACES, personsMax: PERSONS, daysSelectable: false, waitlist: true, lastDay: DAY });
        // a date saved before the waiting list: off
        expect(draftOf({ ...FEST, registration: { places: PLACES, personsMax: PERSONS, daysSelectable: false, lastDay: null } }, VIEWS).waitlist).toBe(false);
        draft.registration = false;
        expect(toRequest(draft).registration).toBeNull();
    });

    it('namesWhatIsThereAndTellsWhatIsOver', () => {
        expect(titleOf(OLD, 'de')).toBe('Old fair');
        expect(categoryName(PARENTS, 'en')).toBe('Parents');
        expect(categoryName(SPORT, 'en')).toBe('Sport');
        expect(isPast(OLD, TODAY)).toBe(true);
        expect(isPast({ ...OLD, repeat: { every: 'MONTHLY', until: DAY } }, TODAY)).toBe(false);
        expect(splitByToday([OLD, FEST], TODAY)).toEqual({ coming: [FEST], past: [OLD] });
        expect(todayOf(new Date(2026, 11, 8))).toBe(TODAY);
        expect(toggled(['a'], 'b')).toEqual(['a', 'b']);
        expect(toggled(['a', 'b'], 'a')).toEqual(['b']);
    });

    it('writesWhenAsTheBrowserDoes', () => {
        expect(whenLabel(FEST, 'de')).toContain('18:00–20:30');
        expect(whenLabel({ ...FEST, endTime: null }, 'de')).toMatch(/18:00$/);
        expect(whenLabel({ ...OLD, endDate: '2020-01-12' }, 'de')).toContain('2020');
    });
});

describe('EventsSlice', () => {
    const loaded = reducer(reducer(undefined, loadEvents.pending('l1')), loadEvents.fulfilled({ events: [FEST], categories: [SPORT, PARENTS], scope: { all: false, categories: ['c2'] } }, 'l1'));

    it('keepsTheDraftInTheStore', () => {
        let state = reducer(loaded, eventDialogOpened({ event: null, views: VIEWS, day: DAY }));
        state = reducer(state, draftChanged({ startTime: '09:00', endDate: '2030-05-06' }));
        // repeated: the end over several days goes, the last time is asked for instead
        expect(reducer(state, draftChanged({ repeat: 'MONTHLY' })).dialog.draft.endDate).toBe('');
        state = reducer(state, draftChanged({ endDate: '' }));
        state = reducer(state, draftTextChanged({ view: 'de', field: 'title', value: 'Elternabend' }));
        state = reducer(state, draftCategoryToggled('c2'));
        expect(state.dialog.draft).toMatchObject({ startTime: '09:00', categories: ['c2'] });
        expect(state.dialog.draft.texts.de.title).toBe('Elternabend');
        const refused = reducer(reducer(state, saveEvent.pending('s1')), saveEvent.rejected(null, 's1', undefined, { code: 'events.endBeforeStart' }));
        expect(refused.dialog.saving).toBe(false);
        expect(refused.error.code).toBe('events.endBeforeStart');
        const saved = reducer(state, saveEvent.fulfilled({ title: 'Elternabend' }, 's2'));
        expect(saved.dialog).toBeNull();
        expect(saved.message.key).toBe('events.saved');
        expect(reducer(state, eventDialogClosed()).dialog).toBeNull();
        expect(reducer(loaded, eventDialogOpened({ event: FEST, views: VIEWS })).dialog.draft.id).toBe('e1');
    });

    it('offersOnlyTheCategoriesOfThePerson', () => {
        expect(choosableCategories(loaded.categories, loaded.scope)).toEqual([PARENTS]);
        expect(choosableCategories(loaded.categories, { all: true, categories: [] })).toHaveLength(2);
    });

    it('saysWhatHappenedToCategoriesAndDates', () => {
        expect(reducer(loaded, removeEvent.fulfilled({ title: 'Sportfest' }, 'r')).message.key).toBe('events.removed');
        expect(reducer(loaded, createCategory.fulfilled({ name: 'Ferien' }, 'c')).message.key).toBe('events.categoryCreated');
        expect(reducer(loaded, renameCategory.fulfilled({ name: 'Ferien' }, 'n')).message.key).toBe('events.categoryRenamed');
        expect(reducer(loaded, removeCategory.fulfilled({ name: 'Ferien' }, 'd')).message.key).toBe('events.categoryRemoved');
        expect(reducer(loaded, removeCategory.rejected(null, 'd', undefined, { code: 'events.categoryInUse' })).error.code).toBe('events.categoryInUse');
        expect(reducer(reducer(undefined, loadEvents.pending('l')), loadEvents.rejected(null, 'l', undefined, { code: null })).loading).toBe(false);
    });
});

describe('EventsRequests', () => {
    it('sendsNewAndChangedDatesAndCategories', async () => {
        apiGet.mockResolvedValue({ data: [] });
        post.mockResolvedValue({ data: {} });
        put.mockResolvedValue({ data: {} });
        remove.mockResolvedValue({ data: {} });
        store.dispatch(eventDialogOpened({ event: null, views: ['de'], day: DAY }));
        store.dispatch(draftTextChanged({ view: 'de', field: 'title', value: 'Sportfest' }));
        await store.dispatch(saveEvent());
        expect(post).toHaveBeenCalledWith('/api/admin/events', expect.objectContaining({ titles: { de: 'Sportfest' } }));
        store.dispatch(eventDialogOpened({ event: FEST, views: ['de'] }));
        await store.dispatch(saveEvent());
        expect(put).toHaveBeenCalledWith('/api/admin/events/e1', expect.objectContaining({ startTime: '18:00' }));
        await store.dispatch(removeEvent({ id: 'e1', title: 'Sportfest' }));
        expect(remove).toHaveBeenCalledWith('/api/admin/events/e1');
        await store.dispatch(createCategory({ view: 'de', name: 'Ferien' }));
        expect(post).toHaveBeenCalledWith('/api/admin/event-categories', { names: { de: 'Ferien' } });
        await store.dispatch(renameCategory({ category: PARENTS, view: 'de', name: 'Familie' }));
        expect(put).toHaveBeenCalledWith('/api/admin/event-categories/c2', { names: { de: 'Familie', en: 'Parents' } });
        await store.dispatch(removeCategory({ id: 'c2', name: 'Familie' }));
        expect(remove).toHaveBeenCalledWith('/api/admin/event-categories/c2');
    });

    it('keepsTheReasonWhenTheServerRefuses', async () => {
        post.mockRejectedValueOnce({ code: 'events.outside' });
        store.dispatch(eventDialogOpened({ event: null, views: ['de'], day: DAY }));
        const result = await store.dispatch(saveEvent());
        expect(result.payload.code).toBe('events.outside');
        expect(store.getState().events.dialog).not.toBeNull();
        for (const request of [removeEvent({ id: 'x', title: 'x' }), createCategory({ view: 'de', name: 'x' }), renameCategory({ category: SPORT, view: 'de', name: 'x' }),
            removeCategory({ id: 'x', name: 'x' })]) {
            remove.mockRejectedValueOnce({});
            post.mockRejectedValueOnce({});
            put.mockRejectedValueOnce({});
            expect((await store.dispatch(request)).type).toMatch(/rejected$/);
        }
        apiGet.mockRejectedValueOnce({});
        expect((await store.dispatch(loadEvents())).type).toMatch(/rejected$/);
    });
});
