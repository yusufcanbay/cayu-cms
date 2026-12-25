// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.response?.data?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { createNewPage, loadNewPageMenu, loadNewPageParents, loadNewPageTemplates, removePageTemplate } from '../../../src/domains/pages/control/NewPageRequests.js';
import { newPageChosen, newPageOpened, newPageSlugRefused, newPageSlugTyped, newPageTitleTyped } from '../../../src/domains/pages/entity/NewPageSlice.js';
import { publishCheckOpened, aiCheckOpened } from '../../../src/domains/accessibility/entity/PageCheckSlice.js';
import { ignoreWordBeforePublishing, runAiCheck } from '../../../src/domains/accessibility/control/PageCheckRequests.js';
import { withoutWord } from '../../../src/domains/accessibility/entity/AccessibilityModel.js';

const answer = (data) => Promise.resolve({ data });
const newPage = () => store.getState().newPage;

/** A hint about a word, and one about another rule. */
const WORD = { rule: 'spelling', values: { word: 'Praxisflow' } };
const OTHER = { rule: 'altText', values: {} };

const HOME = { labels: { de: 'Start' }, pageId: 'p1', url: null, level: 0 };
const PRACTICE = { labels: { de: 'Praxis' }, pageId: 'p2', url: null, level: 0 };
const TEAM = { labels: { de: 'Team' }, pageId: 'p3', url: null, level: 1 };
const NEWS = { labels: { de: 'Aktuelles' }, pageId: 'p4', url: null, level: 0 };

/** The dialog with the menu Start, Praxis (Team below it): "Kontakt" is to go below the entry with this label. */
async function openedBelow(label) {
    const shown = [HOME, PRACTICE, TEAM];
    apiGet.mockReturnValueOnce(answer(structuredClone(shown)));
    await store.dispatch(loadNewPageMenu());
    store.dispatch(newPageTitleTyped('Kontakt'));
    store.dispatch(newPageChosen({ key: 'menu', value: String(shown.findIndex(entry => entry.labels.de === label)) }));
}

/** "Anlegen" clicked while the server has this menu by now. */
async function createdWithMenu(menuNow) {
    post.mockReturnValueOnce(answer({ id: 'p9' }));
    apiGet.mockImplementation(() => answer(structuredClone(menuNow)));
    put.mockReturnValueOnce(answer([]));
    return store.dispatch(createNewPage('de'));
}

describe('NewPage', () => {
    beforeEach(() => {
        // also the answers a test left over
        vi.resetAllMocks();
        store.dispatch(newPageOpened({ type: 'PAGE', menu: 'main' }));
    });

    it('suggestsTheAddressFromTheTitleUntilItIsEdited', () => {
        store.dispatch(newPageTitleTyped('Über uns'));
        expect(newPage().draft.slug).toBe('ueber-uns');
        store.dispatch(newPageSlugTyped('team'));
        store.dispatch(newPageTitleTyped('Unser Team'));
        expect(newPage().draft).toMatchObject({ title: 'Unser Team', slug: 'team', slugEdited: true });
    });

    it('createsThePageAndItsMenuEntry', async () => {
        store.dispatch(newPageTitleTyped('Kontakt'));
        store.dispatch(newPageChosen({ key: 'template', value: 'contact' }));
        post.mockReturnValueOnce(answer({ id: 'p9' }));
        // the list of pages loaded again, then the main menu the page goes into
        apiGet.mockImplementation(() => answer([]));
        put.mockReturnValueOnce(answer([]));
        const created = await store.dispatch(createNewPage('de'));
        expect(created.payload).toEqual({ id: 'p9' });
        expect(post.mock.calls[0][1]).toEqual({ type: 'PAGE', translations: { de: { slug: 'kontakt', title: 'Kontakt' } }, template: 'contact', areaPage: null });
        expect(put).toHaveBeenCalled();
        expect(newPage().saving).toBe(false);
    });

    it('saysThatThePageExistsWhenOnlyItsMenuEntryIsRefused', async () => {
        store.dispatch(newPageTitleTyped('Kontakt'));
        post.mockReturnValueOnce(answer({ id: 'p9' }));
        apiGet.mockImplementation(() => answer([]));
        put.mockReturnValueOnce(Promise.reject({ response: { data: { code: 'menu.tooManyMainEntries' } } }));
        const created = await store.dispatch(createNewPage('de'));
        // created — an error here would leave the dialog open, and the next try would meet a taken address
        expect(created.error).toBeUndefined();
        expect(created.payload).toEqual({ id: 'p9' });
        expect(created.meta.menuError).toMatchObject({ code: 'menu.tooManyMainEntries' });
        expect(newPage()).toMatchObject({ saving: false, error: null });
    });

    it('putsThePageBelowTheChosenEntryAlsoWhenTheMenuChangedMeanwhile', async () => {
        await openedBelow('Praxis');
        // somebody else put a new entry in front
        const created = await createdWithMenu([NEWS, HOME, PRACTICE, TEAM]);
        expect(created.meta.menuError).toBeNull();
        const saved = put.mock.calls[0][1];
        expect(saved.map(entry => entry.labels.de)).toEqual(['Aktuelles', 'Start', 'Praxis', 'Team', 'Kontakt']);
        expect(saved.at(-1)).toMatchObject({ pageId: 'p9', level: 1 });
    });

    it('leavesTheMenuAloneWhenTheChosenEntryIsGone', async () => {
        await openedBelow('Praxis');
        const created = await createdWithMenu([HOME, NEWS]);
        expect(created.payload).toEqual({ id: 'p9' });
        expect(created.meta.menuError).toMatchObject({ fallbackKey: 'pages.new.parentGone' });
        expect(put).not.toHaveBeenCalled();
    });

    it('putsThePageBelowThePageOfTheAreaWithoutTouchingTheMenu', async () => {
        // with areas (ticket #34): the server sends only the pages of the area, the first is preset
        apiGet.mockReturnValueOnce(answer([{ id: 'a1' }, { id: 'a2' }]));
        await store.dispatch(loadNewPageParents());
        expect(newPage().draft.areaPage).toBe('a1');
        store.dispatch(newPageChosen({ key: 'areaPage', value: 'a2' }));
        store.dispatch(newPageTitleTyped('Team'));
        post.mockReturnValueOnce(answer({ id: 'p9' }));
        apiGet.mockImplementation(() => answer([]));
        await store.dispatch(createNewPage('de'));
        expect(post.mock.calls[0][1]).toMatchObject({ areaPage: 'a2' });
        // the server put it into the menu itself
        expect(put).not.toHaveBeenCalled();
    });

    it('showsATakenAddressAtTheAddress', async () => {
        store.dispatch(newPageChosen({ key: 'menu', value: 'none' }));
        post.mockReturnValueOnce(Promise.reject({ response: { data: { code: 'page.slugTaken' } } }));
        await store.dispatch(createNewPage('de'));
        expect(newPage()).toMatchObject({ slugError: 'errors.page.slugTaken', error: null });
        store.dispatch(newPageSlugRefused('pages.new.slugInvalid'));
        expect(newPage().slugError).toBe('pages.new.slugInvalid');
    });

    it('loadsTemplatesAndMenuAndDeletesAnOwnTemplate', async () => {
        apiGet.mockReturnValueOnce(answer([{ id: 't1' }]));
        await store.dispatch(loadNewPageTemplates());
        apiGet.mockReturnValueOnce(answer([{ labels: { de: 'Start' } }]));
        await store.dispatch(loadNewPageMenu());
        expect(newPage()).toMatchObject({ templates: [{ id: 't1' }], mainMenu: [{ labels: { de: 'Start' } }] });
        store.dispatch(newPageChosen({ key: 'template', value: 't1' }));
        remove.mockReturnValueOnce(answer(null));
        apiGet.mockReturnValueOnce(answer([]));
        await store.dispatch(removePageTemplate('t1'));
        expect(newPage()).toMatchObject({ templates: [], draft: { template: '' } });
    });
});

describe('PageCheck', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('takesTheHintsOfAnIgnoredWordFromEveryViewOfItsLanguage', async () => {
        const groups = [{ view: 'de', hints: [WORD, OTHER] }, { view: 'de-x-easy', hints: [WORD] }, { view: 'en', hints: [WORD] }];
        expect(withoutWord(groups, WORD, 'de').map(group => group.hints.length)).toEqual([1, 0, 1]);

        store.dispatch(publishCheckOpened(groups));
        post.mockReturnValueOnce(answer(null));
        await store.dispatch(ignoreWordBeforePublishing({ hint: WORD, view: 'de' }));
        expect(store.getState().pageCheck.hints.map(group => group.hints.length)).toEqual([1, 0, 1]);
        // what was passed in stays as it was
        expect(groups[0].hints).toHaveLength(2);
    });

    it('runsTheAiCheckForEachViewAndSaysWhenItFailed', async () => {
        store.dispatch(aiCheckOpened());
        post.mockImplementation((url) => answer({ hints: url.includes('view=en') ? [] : [OTHER] }));
        await store.dispatch(runAiCheck({ pageId: 'p1', views: ['de', 'en'] }));
        expect(store.getState().pageCheck.ai).toMatchObject({ step: 'done' });
        expect(store.getState().pageCheck.ai.groups).toHaveLength(2);

        post.mockReturnValueOnce(Promise.reject(new Error('offline')));
        await store.dispatch(runAiCheck({ pageId: 'p1', views: ['de'] }));
        expect(store.getState().pageCheck.ai).toMatchObject({ step: 'ask', error: { fallbackKey: 'accessibility.ai.failed' } });
    });
});
