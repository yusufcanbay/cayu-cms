import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { entryName, leadsToDraft, targetOf, withPage, withTarget } from '../../../src/domains/menu/entity/MenuEntries.js';
import reducer, { entryAdded, entryIndented, entryMoved, entryRemoved, labelTyped, pageChosen, targetChosen }
    from '../../../src/domains/menu/entity/MenuSlice.js';
import { openMenus, saveMenuOf } from '../../../src/domains/menu/control/MenuRequests.js';

/** One place down (MenuModel.moveEntry). */
const DOWN = 1;

const HOME = { id: 'p1', status: 'PUBLISHED', translations: { de: { title: 'Start' }, 'de-x-easy': { title: 'Anfang' }, en: { title: 'Home' } } };
const NEWS = { id: 'p2', status: 'DRAFT', translations: { de: { title: 'Neues' } } };
const PAGES = [HOME, NEWS];

describe('MenuEntries', () => {
    it('leadsToALinkOnlyWithoutAPage', () => {
        expect(targetOf({ pageId: null, url: null })).toBe('page');
        expect(targetOf({ pageId: null, url: '' })).toBe('url');
        const item = { pageId: 'p1', url: null, labels: {} };
        withTarget(item, 'url');
        expect(item).toMatchObject({ pageId: null, url: '' });
        withTarget(item, 'page');
        expect(item.url).toBeNull();
    });

    it('fillsOnlyEmptyLabelsWithThePageTitlesAndNotThoseOfEasyLanguage', () => {
        const item = { pageId: null, url: 'https://x', labels: { de: 'Willkommen' } };
        withPage(item, HOME);
        expect(item).toEqual({ pageId: 'p1', url: null, labels: { de: 'Willkommen', en: 'Home' } });
    });

    it('namesAnEntryAndKnowsWhenItsPageIsNotOnline', () => {
        expect(entryName({ labels: { de: ' Praxis ' }, pageId: 'p1' }, PAGES, 'de')).toBe('Praxis');
        expect(entryName({ labels: {}, pageId: 'p1' }, PAGES, 'de')).toBe('Start');
        expect(entryName({ labels: {}, url: 'https://x' }, PAGES, 'de')).toBe('https://x');
        expect(leadsToDraft({ pageId: 'p2' }, PAGES)).toBe(true);
        expect(leadsToDraft({ pageId: null }, PAGES)).toBe(false);
    });
});

describe('MenuSlice', () => {
    const entry = (name, level = 0) => ({ labels: { de: name }, pageId: null, url: null, level });
    const opened = reducer(undefined, openMenus.fulfilled({ menus: { MAIN: [entry('A'), entry('B')] }, icons: [] }, 'o1'));

    it('changesTheMenuByItsEventsAndMarksItUnsaved', () => {
        let state = reducer(opened, entryMoved({ menu: 'MAIN', index: 0, direction: DOWN }));
        expect(state.menus.MAIN.map(item => item.labels.de)).toEqual(['B', 'A']);
        state = reducer(state, entryIndented({ menu: 'MAIN', index: 1 }));
        expect(state.menus.MAIN[1].level).toBe(1);
        state = reducer(state, entryAdded({ menu: 'MAIN', parent: 0 }));
        expect(state.added).toEqual({ menu: 'MAIN', index: 2 });
        state = reducer(state, labelTyped({ menu: 'MAIN', index: 2, view: 'de', label: 'C' }));
        state = reducer(state, entryRemoved({ menu: 'MAIN', index: 0 }));
        expect(state.menus.MAIN.map(item => [item.labels.de, item.level])).toEqual([['A', 0], ['C', 0]]);
        expect(state.dirty).toEqual({ MAIN: true });
        expect(opened.menus.MAIN.map(item => item.labels.de)).toEqual(['A', 'B']);
    });

    it('takesAPageOrALinkAndNamesTheSavedMenu', () => {
        let state = reducer(opened, targetChosen({ menu: 'MAIN', index: 0, target: 'url' }));
        expect(state.menus.MAIN[0].url).toBe('');
        state = reducer(state, saveMenuOf.pending('s1', 'MAIN'));
        state = reducer(state, saveMenuOf.fulfilled('MAIN', 's1', 'MAIN'));
        expect(state).toMatchObject({ dirty: { MAIN: false }, saved: 'MAIN' });
    });

    it('staysUnsavedWhenChangedWhileBeingSavedOrRefused', () => {
        const typed = (label) => labelTyped({ menu: 'MAIN', index: 0, view: 'de', label });
        const saving = reducer(reducer(opened, typed('Neu')), saveMenuOf.pending('s1', 'MAIN'));

        const changed = reducer(reducer(saving, typed('Neuer')), saveMenuOf.fulfilled('MAIN', 's1', 'MAIN'));
        expect(changed).toMatchObject({ dirty: { MAIN: true }, saved: null });
        expect(changed.menus.MAIN[0].labels.de).toBe('Neuer');

        const refused = reducer(saving, saveMenuOf.rejected(null, 's1', 'MAIN', { fallbackKey: 'errors.invalidInput' }));
        expect(refused).toMatchObject({ dirty: { MAIN: true }, error: { fallbackKey: 'errors.invalidInput' } });
    });
});

describe('MenuRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        put.mockReset();
    });

    it('opensBothMenusAndSavesOneAsTheServerTakesIt', async () => {
        apiGet.mockImplementation(async (url) => {
            const answers = { '/api/admin/menus/MAIN': [{ labels: { de: 'A', en: ' ' }, pageId: 'p1', url: 'x', level: 0, button: true }],
                '/api/admin/components/icons': [], '/api/admin/settings/site': { defaultLanguage: 'de' },
                '/api/admin/pages': PAGES };
            return { data: answers[url] };
        });
        put.mockResolvedValue({ data: [] });
        await store.dispatch(openMenus());
        expect(store.getState().pages.list).toEqual(PAGES);
        await store.dispatch(saveMenuOf('MAIN'));
        expect(put).toHaveBeenCalledWith('/api/admin/menus/MAIN', [{ labels: { de: 'A' }, pageId: 'p1', url: null, level: 0, icon: null, button: true }]);
    });
});
