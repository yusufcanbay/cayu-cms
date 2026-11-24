import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { asksNotOnline, linkingPages, listAddress, listedPages, pageStatus, viewState } from '../../../src/domains/pages/entity/PageList.js';
import reducer, { filterChosen, pageListSaid } from '../../../src/domains/pages/entity/PageListSlice.js';
import { openPageList, runPageAction } from '../../../src/domains/pages/control/PagesRequests.js';

/** A language view with two texts missing. */
const TWO_MISSING = ['title', 'b1'];

const ONLINE = { id: 'p1', status: 'PUBLISHED', unpublishedChanges: false };
const CHANGED = { id: 'p2', status: 'PUBLISHED', unpublishedChanges: true };
const DRAFT = { id: 'p3', status: 'DRAFT' };
const PAGES = [ONLINE, CHANGED, DRAFT];

describe('PageList', () => {
    it('namesTheStatusOfAPageAndOfEachView', () => {
        expect(PAGES.map(pageStatus)).toEqual(['published', 'changed', 'draft']);
        expect(viewState({ published: true, missing: [] })).toEqual({ kind: 'published', missing: 0 });
        expect(viewState({ published: false, missing: TWO_MISSING })).toEqual({ kind: 'missing', missing: TWO_MISSING.length });
        expect(viewState({ published: false, missing: [] })).toEqual({ kind: 'notPublished', missing: 0 });
    });

    it('filtersThePagesNotOnlineAndKeepsItInTheAddress', () => {
        expect(listedPages(PAGES, false)).toEqual({ shown: PAGES, notOnline: [CHANGED, DRAFT] });
        expect(listedPages(PAGES, true).shown).toEqual([CHANGED, DRAFT]);
        expect(listAddress(true)).toBe('/admin/pages?filter=not-online');
        expect(listAddress(false)).toBe('/admin/pages');
        expect([asksNotOnline('?filter=not-online'), asksNotOnline('')]).toEqual([true, false]);
    });

    it('findsThePagesThatLinkHereAndLeavesOutThoseGone', () => {
        expect(linkingPages(['p3', 'gone', 'p1'], PAGES)).toEqual([DRAFT, ONLINE]);
    });
});

describe('PageListSlice', () => {
    it('keepsTheFilterAndWhatWasSaid', () => {
        let state = reducer(undefined, filterChosen(true));
        state = reducer(state, pageListSaid({ key: 'pages.new.done', values: { title: 'Neu' } }));
        expect(state).toMatchObject({ notOnlineOnly: true, message: { key: 'pages.new.done' }, error: null });
        state = reducer(state, runPageAction.rejected(null, 'r1', {}, { fallbackKey: 'errors.generic' }));
        expect(state).toMatchObject({ error: { fallbackKey: 'errors.generic' } });
    });
});

describe('PagesRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        post.mockReset();
    });

    it('putsAPageOnlineSaysSoAndLoadsTheListAgain', async () => {
        apiGet.mockImplementation(async (url) => {
            const answers = { '/api/admin/pages': PAGES, '/api/admin/settings/site': { defaultLanguage: 'de' }, '/api/admin/settings/home-page': { pageId: 'p1' } };
            return { data: answers[url] };
        });
        post.mockResolvedValue({ data: {} });
        await store.dispatch(openPageList());
        expect(store.getState()).toMatchObject({ pageList: { loading: false }, pages: { list: PAGES }, site: { homePageId: 'p1' } });
        await store.dispatch(runPageAction({ action: 'publish', id: 'p3', title: 'Neu' }));
        expect(post).toHaveBeenCalledWith('/api/admin/pages/p3/publish');
        expect(store.getState().pageList.message).toEqual({ key: 'pages.publish.done', values: { title: 'Neu' } });
    });
});
