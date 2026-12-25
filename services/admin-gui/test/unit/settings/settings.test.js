import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, put as apiPut } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { defaultLanguageChosen, draftChanged, languageToggled } from '../../../src/domains/settings/entity/SettingsSlice.js';
import { draftFromSite, homePageChoices, siteToSave, withLanguage } from '../../../src/domains/settings/entity/SettingsDraft.js';
import { openSettings, saveSettings } from '../../../src/domains/settings/control/SettingsRequests.js';

const SITE = { name: 'Praxis', defaultLanguage: 'de', languages: ['de', 'en'], easyLanguages: ['de'], searchEngines: true };

describe('SettingsDraft', () => {
    it('copiesTheListsAndHasNoStartPageAsEmptyChoice', () => {
        const draft = draftFromSite(SITE, null);
        expect(draft).toMatchObject({ homePageId: '', searchEngines: true });
        draft.languages.push('fr');
        expect(SITE.languages).toEqual(['de', 'en']);
        expect(draftFromSite({ ...SITE, searchEngines: undefined }, 'p1')).toMatchObject({ homePageId: 'p1', searchEngines: true });
    });

    it('dropsTheEasyLanguageOfALanguageNoLongerOffered', () => {
        const draft = draftFromSite({ ...SITE, easyLanguages: ['de', 'en'] }, null);
        expect(withLanguage(draft, 'languages', 'en', false)).toMatchObject({ languages: ['de'], easyLanguages: ['de'] });
        expect(withLanguage(draft, 'languages', 'en', true).languages).toEqual(['de', 'en']);
        expect(withLanguage(draft, 'easyLanguages', 'en', false)).toMatchObject({ languages: ['de', 'en'], easyLanguages: ['de'] });
    });

    it('savesTheNameWithoutSpacesAndOffersOnlyPagesAsStartPage', () => {
        expect(siteToSave({ ...draftFromSite(SITE, null), name: '  Praxis  ' })).toMatchObject({ name: 'Praxis', theme: 'klar' });
        expect(homePageChoices([{ id: 'a', type: 'PAGE' }, { id: 'b', type: 'POST' }])).toEqual([{ id: 'a', type: 'PAGE' }]);
    });
});

describe('SettingsSlice', () => {
    const opened = reducer(undefined, openSettings.fulfilled({ site: SITE, languages: { supported: ['de', 'en', 'fr'], easySupported: ['de'] },
        homePageId: null }, 'r1'));

    it('changesTheDraftByItsEvents', () => {
        let state = reducer(opened, draftChanged({ name: 'Neu' }));
        state = reducer(state, defaultLanguageChosen('fr'));
        state = reducer(state, languageToggled({ list: 'languages', code: 'en', on: false }));
        expect(state.draft).toMatchObject({ name: 'Neu', defaultLanguage: 'fr', languages: ['de', 'fr'] });
        expect(state.loading).toBe(false);
    });

    it('saysSavedOrTheErrorAndStartsFreshWhenOpenedAgain', () => {
        let state = reducer(opened, saveSettings.pending('s1'));
        expect(state).toMatchObject({ saving: true, message: null, error: null });
        state = reducer(state, saveSettings.fulfilled(null, 's1'));
        expect(state).toMatchObject({ saving: false, message: 'settings.saved' });
        state = reducer(state, saveSettings.rejected(null, 's2', undefined, { code: 'site.nameMissing' }));
        expect(state).toMatchObject({ saving: false, error: { code: 'site.nameMissing' } });
        expect(reducer(state, openSettings.pending('r2'))).toMatchObject({ loading: true, draft: null, error: null, message: null });
    });
});

describe('SettingsRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        apiPut.mockReset();
    });

    it('opensWithTheWebsiteAndSavesTheDraft', async () => {
        apiGet.mockImplementation(async (url) => {
            const answers = { '/api/admin/settings/site': SITE, '/api/admin/settings/languages': { supported: ['de', 'en'], easySupported: ['de'] },
                '/api/admin/settings/home-page': { pageId: 'p1' }, '/api/admin/pages': [{ id: 'p1', type: 'PAGE' }] };
            return { data: answers[url] };
        });
        apiPut.mockImplementation(async (url, body) => ({ data: body }));
        await store.dispatch(openSettings());
        expect(store.getState().settings.draft).toMatchObject({ name: 'Praxis', homePageId: 'p1' });
        expect(store.getState().pages.list).toEqual([{ id: 'p1', type: 'PAGE' }]);

        store.dispatch(draftChanged({ name: ' Neu ', homePageId: '' }));
        await store.dispatch(saveSettings());
        expect(apiPut).toHaveBeenCalledWith('/api/admin/settings/site', expect.objectContaining({ name: 'Neu' }));
        expect(apiPut).toHaveBeenCalledWith('/api/admin/settings/home-page', { pageId: null });
        expect(store.getState().settings.message).toBe('settings.saved');
    });

    it('savesTheStartPageOnlyWhenAnotherWasChosen', async () => {
        // each of the two requests builds the website anew
        apiGet.mockImplementation(async (url) => {
            const answers = { '/api/admin/settings/site': SITE, '/api/admin/settings/languages': { supported: ['de'], easySupported: ['de'] },
                '/api/admin/settings/home-page': { pageId: 'p1' }, '/api/admin/pages': [] };
            return { data: answers[url] };
        });
        apiPut.mockImplementation(async (url, body) => ({ data: body }));
        const saved = () => apiPut.mock.calls.map(([url]) => url);
        await store.dispatch(openSettings());

        store.dispatch(draftChanged({ name: 'Neu' }));
        await store.dispatch(saveSettings());
        expect(saved()).toEqual(['/api/admin/settings/site']);

        store.dispatch(draftChanged({ homePageId: 'p2' }));
        await store.dispatch(saveSettings());
        expect(saved()).toContain('/api/admin/settings/home-page');

        // saved once: from now on that is the start page
        apiPut.mockClear();
        await store.dispatch(saveSettings());
        expect(saved()).toEqual(['/api/admin/settings/site']);
    });

    it('showsTheLoadErrorWhenOpeningFails', async () => {
        apiGet.mockRejectedValue(new Error('down'));
        await store.dispatch(openSettings());
        expect(store.getState().settings).toMatchObject({ loading: false, draft: null, error: { fallbackKey: 'errors.load', cancelled: false } });
    });
});
