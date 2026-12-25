import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import accessibility from '../../../src/domains/accessibility/entity/AccessibilitySlice.js';
import pageCheck, { aiCheckOpened } from '../../../src/domains/accessibility/entity/PageCheckSlice.js';
import { checkSite, ignoreWord, openSignLanguage, openWords } from '../../../src/domains/accessibility/control/AccessibilityRequests.js';
import { runAiCheck } from '../../../src/domains/accessibility/control/PageCheckRequests.js';
import events, { eventDialogOpened, eventsPageOpened } from '../../../src/domains/events/entity/EventsSlice.js';
import { loadEvents, removeEvent } from '../../../src/domains/events/control/EventsRequests.js';
import registrations, { registrationsOpened } from '../../../src/domains/registrations/entity/RegistrationsSlice.js';
import { loadRegistrationDetails, loadRegistrations, removeRegistration } from '../../../src/domains/registrations/control/RegistrationsRequests.js';
import users, { selectUsers, usersPageOpened } from '../../../src/domains/users/entity/UsersSlice.js';
import { changeRole, loadUsers } from '../../../src/domains/users/control/UsersRequests.js';
import pageList from '../../../src/domains/pages/entity/PageListSlice.js';
import { openPageList } from '../../../src/domains/pages/control/PagesRequests.js';
import { loadPages } from '../../../src/domains/pages/control/PageControl.js';

/** Two requests of the same kind: the older one answers last. */
const OLDER = 'request-1';
const NEWER = 'request-2';
const OFFLINE = { code: null, fallbackKey: 'errors.load' };

const run = (reducer, ...actions) => actions.reduce(reducer, undefined);

const eventsAnswer = (title) => ({ events: [{ id: title }], categories: [], scope: { all: true, categories: [] } });

/** What each list holds once both requests were sent, the newer one answered and then the older one: with an answer or an error. */
const LISTS = [
    { name: 'the check of the website', reducer: accessibility, thunk: checkSite, answer: (name) => [{ title: name }], shown: (state) => state.pages[0].title },
    { name: 'the dates', reducer: events, thunk: loadEvents, answer: eventsAnswer, shown: (state) => state.list[0].id },
    { name: 'the dates with registration', reducer: registrations, thunk: loadRegistrations, answer: (name) => [{ eventId: name }], shown: (state) => state.list[0].eventId },
    { name: 'the people', reducer: users, thunk: loadUsers, answer: (name) => [{ id: name }], shown: (state) => selectUsers(state)[0].id },
];

describe.each(LISTS)('$name', ({ reducer, thunk, answer, shown }) => {
    const answered = run(reducer, thunk.pending(OLDER), thunk.pending(NEWER), thunk.fulfilled(answer('new'), NEWER));

    it('keepsTheNewestAnswerWhenAnOlderOneComesLater', () => {
        expect(shown(answered)).toBe('new');
        expect(shown(reducer(answered, thunk.fulfilled(answer('old'), OLDER)))).toBe('new');
    });

    it('doesNotReportAnOlderRequestThatFailed', () => {
        expect(reducer(answered, thunk.rejected(null, OLDER, undefined, OFFLINE)).error).toBeNull();
        expect(reducer(answered, thunk.rejected(null, NEWER, undefined, OFFLINE)).error).toEqual(OFFLINE);
    });
});

describe('the AI check', () => {
    const FOUND = [{ view: 'de', hints: [{ blockId: 'b-of-the-page-before' }] }];
    const asked = { pageId: 'p1', views: ['de'] };

    it('doesNotShowTheAnswerForTheDialogClosedBefore', () => {
        const nextDialog = run(pageCheck, runAiCheck.pending(OLDER, asked), aiCheckOpened());
        expect(pageCheck(nextDialog, runAiCheck.fulfilled(FOUND, OLDER, asked)).ai).toMatchObject({ step: 'ask', groups: [] });
        expect(pageCheck(nextDialog, runAiCheck.rejected(null, OLDER, asked, OFFLINE)).ai.error).toBeNull();
        const running = pageCheck(nextDialog, runAiCheck.pending(NEWER, asked));
        expect(pageCheck(running, runAiCheck.fulfilled(FOUND, OLDER, asked)).ai.step).toBe('running');
        expect(pageCheck(running, runAiCheck.fulfilled(FOUND, NEWER, asked)).ai).toMatchObject({ step: 'done', groups: FOUND });
    });
});

describe('the people of a date', () => {
    const second = run(registrations, registrationsOpened('e1'), loadRegistrationDetails.pending(OLDER, 'e1'),
        registrationsOpened('e2'), loadRegistrationDetails.pending(NEWER, 'e2'));

    it('goOnLoadingWhenTheRequestForTheDateBeforeFails', () => {
        expect(registrations(second, loadRegistrationDetails.rejected(null, OLDER, 'e1', OFFLINE))).toMatchObject({ loadingDetails: true, error: null });
    });

    it('stillSayThatTheyCouldNotBeLoadedOnceTheListIsThere', () => {
        const state = [loadRegistrations.pending('list'), loadRegistrationDetails.rejected(null, NEWER, 'e2', OFFLINE), loadRegistrations.fulfilled([], 'list')]
            .reduce(registrations, second);
        expect(state.error).toEqual(OFFLINE);
    });
});

describe('a page of the admin opened again', () => {
    it('startsWithoutTheMessagesOfTheLastTime', () => {
        const eventsBefore = run(events, removeEvent.fulfilled({ title: 'Fest' }, 'r'), eventDialogOpened({ event: null, views: ['de'], day: '2030-05-04' }),
            removeEvent.rejected(null, 'r2', undefined, OFFLINE));
        expect(events(eventsBefore, eventsPageOpened())).toMatchObject({ message: null, error: null, dialog: null });

        const people = run(users, changeRole.fulfilled({ name: 'Ben' }, 'c'), changeRole.rejected(null, 'c2', undefined, OFFLINE));
        expect(users(people, usersPageOpened())).toMatchObject({ message: null, error: null });

        const signedOff = run(registrations, removeRegistration.fulfilled({ name: 'Anna' }, 'r', {}), removeRegistration.rejected(null, 'r2', {}, OFFLINE));
        expect(registrations(signedOff, registrationsOpened(null))).toMatchObject({ message: null, error: null });
    });

    it('forgetsTheMessageAboutAWordAndTheErrorsOfTheCards', () => {
        const ignored = run(accessibility, ignoreWord.fulfilled({ language: 'de' }, 'i', { hint: { values: { word: 'hier' } } }),
            openWords.rejected(null, 'w', undefined, OFFLINE), openSignLanguage.rejected(null, 's', undefined, OFFLINE));
        const opened = [checkSite.pending('c'), openWords.pending('w2'), openSignLanguage.pending('s2')].reduce(accessibility, ignored);
        expect(opened.message).toBeNull();
        expect(opened.words).toMatchObject({ loading: true, error: null, message: null });
        expect(opened.signLanguage).toMatchObject({ loading: true, error: null });
    });
});

describe('the list of pages', () => {
    it('keepsTheNewestAnswer', async () => {
        let answerOlder;
        apiGet.mockReturnValueOnce(new Promise((resolve) => { answerOlder = resolve; }));
        const older = loadPages();
        apiGet.mockResolvedValueOnce({ data: [{ id: 'new' }] });
        await loadPages();
        answerOlder({ data: [{ id: 'old' }] });
        // whoever asked gets their own answer, the store keeps the newest
        expect(await older).toEqual([{ id: 'old' }]);
        expect(store.getState().pages.list).toEqual([{ id: 'new' }]);
    });

    it('doesNotReportAnOlderRequestThatFailed', () => {
        const state = run(pageList, openPageList.pending(OLDER), openPageList.pending(NEWER), openPageList.fulfilled(null, NEWER),
            openPageList.rejected(null, OLDER, undefined, OFFLINE));
        expect(state.error).toBeNull();
    });
});
