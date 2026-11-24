import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn() }));

import { get, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { inviteDays, isAdmin, me, productName, setMe, setStatus } from '../../../src/shared/session.js';
import { loadHomePage, loadSite, saveHomePage, saveSite } from '../../../src/domains/settings/control/SettingsControl.js';
import { loadPages, publishPage } from '../../../src/domains/pages/control/PageControl.js';
import { isNotOnline, notOnlineCount } from '../../../src/domains/pages/entity/PagesSlice.js';

describe('session', () => {
    it('keepsThePersonAndTheStatusOfTheServerInTheStore', () => {
        expect(productName()).toBe('CaYu CMS');
        setStatus({ productName: 'Demo' });
        expect(productName()).toBe('Demo');
        expect(inviteDays()).toBe(7);
        setMe({ role: 'ADMIN', name: 'Ada' });
        expect(me().name).toBe('Ada');
        expect(isAdmin()).toBe(true);
        setMe({ role: 'EDITOR' });
        expect(isAdmin()).toBe(false);
        expect(store.getState().session.me.role).toBe('EDITOR');
    });
});

describe('site', () => {
    beforeEach(() => {
        get.mockReset();
        put.mockReset();
    });

    it('putsLoadedAndSavedSettingsIntoTheStoreAndLeavesTheCallerItsOwnObject', async () => {
        get.mockResolvedValue({ data: { name: 'Praxis', languages: ['de'] } });
        const site = await loadSite();
        // the store freezes its copy: the page may still change the object it got, e.g. while typing
        site.name = 'Praxis Dr. Ada';
        expect(store.getState().site.site.name).toBe('Praxis');
        expect(Object.isFrozen(store.getState().site.site)).toBe(true);

        put.mockResolvedValue({ data: { name: 'Praxis Dr. Ada', languages: ['de'] } });
        await saveSite(site);
        expect(store.getState().site.site.name).toBe('Praxis Dr. Ada');
    });

    it('keepsTheStartPage', async () => {
        get.mockResolvedValue({ data: { pageId: 'p1' } });
        expect(await loadHomePage()).toEqual({ pageId: 'p1' });
        expect(store.getState().site.homePageId).toBe('p1');
        put.mockResolvedValue({ data: { pageId: null } });
        await saveHomePage(null);
        expect(store.getState().site.homePageId).toBeNull();
    });
});

describe('pages', () => {
    const draft = { id: 'a', status: 'DRAFT' };
    const changedOnline = { id: 'b', status: 'PUBLISHED', unpublishedChanges: true };
    const online = { id: 'c', status: 'PUBLISHED', unpublishedChanges: false };

    beforeEach(() => {
        get.mockReset();
        post.mockReset();
    });

    it('countsThePagesNotCompletelyOnline', () => {
        expect(isNotOnline(draft)).toBe(true);
        expect(isNotOnline(changedOnline)).toBe(true);
        expect(isNotOnline(online)).toBe(false);
        expect(notOnlineCount([draft, changedOnline, online])).toBe(2);
    });

    it('loadsThePagesAgainAfterPublishing', async () => {
        get.mockResolvedValueOnce({ data: [draft, online] });
        await loadPages();
        expect(notOnlineCount(store.getState().pages.list)).toBe(1);

        post.mockResolvedValue({ data: { id: 'a' } });
        get.mockResolvedValueOnce({ data: [{ ...draft, status: 'PUBLISHED' }, online] });
        await publishPage('a');
        await vi.waitFor(() => expect(notOnlineCount(store.getState().pages.list)).toBe(0));
    });
});
