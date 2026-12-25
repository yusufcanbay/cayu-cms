// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

vi.mock('../../../src/domains/auth/boundary/ConfirmPasskeyDialog.js', () => ({ ensureConfirmed: async () => true }));

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

// the server: the website before and after the export was brought in
const server = vi.hoisted(() => ({ site: null, down: false }));
vi.mock('../../../src/libs/axios.min.js', () => ({ default: { post: async () => {
    server.site = { name: 'Aus der Datei', defaultLanguage: 'en', languages: ['en'], easyLanguages: [], searchEngines: true };
    return { data: { pages: 3, forms: 1, media: 2, mediaMissing: 0, webhooks: 0 } };
} } }));

import { get as apiGet, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { draftChanged } from '../../../src/domains/settings/entity/SettingsSlice.js';
import { openSettings, saveSettings } from '../../../src/domains/settings/control/SettingsRequests.js';
import '../../../src/shared/components/Notice.js';
import '../../../src/domains/settings/boundary/SiteImport.js';

const settings = () => store.getState().settings;

async function importTheFile() {
    const card = document.body.appendChild(document.createElement('cayu-site-import'));
    card._set({ file: new File(['zip'], 'export.zip') });
    await userEvent.click(screen.getByRole('button', { name: /settings\.import\.button/ }));
    await userEvent.click(await screen.findByRole('button', { name: 'settings.import.confirm' }));
}

describe('the settings after an export was brought in', () => {
    beforeEach(async () => {
        document.body.replaceChildren();
        put.mockReset();
        put.mockResolvedValue({ data: {} });
        Object.assign(server, { down: false, site: { name: 'Vorher', defaultLanguage: 'de', languages: ['de'], easyLanguages: [], searchEngines: true } });
        apiGet.mockImplementation(async (url) => {
            if (server.down) {
                throw new Error('down');
            }
            const answers = { '/api/admin/settings/site': server.site, '/api/admin/settings/languages': { supported: ['de', 'en'], easySupported: ['de'] },
                '/api/admin/pages': [] };
            return { data: answers[url] ?? null };
        });
        await store.dispatch(openSettings());
    });

    it('areThoseOfTheFileSoSavingDoesNotBringTheOldOnesBack', async () => {
        store.dispatch(draftChanged({ name: 'Getippt' }));
        await importTheFile();
        await waitFor(() => expect(settings().draft).toMatchObject({ name: 'Aus der Datei', defaultLanguage: 'en', languages: ['en'] }));
        expect(settings()).toMatchObject({ loading: false, outdated: false });
        // what was brought in is still said
        expect(screen.getByText('settings.import.done')).toBeTruthy();
    });

    it('areNotSavedWhileTheOldOnesAreStillShown', async () => {
        // the export came in, but the new settings cannot be loaded
        server.down = true;
        await importTheFile();
        await waitFor(() => expect(settings().error).toMatchObject({ fallbackKey: 'errors.load' }));
        expect(settings().outdated).toBe(true);
        await store.dispatch(saveSettings());
        expect(put).not.toHaveBeenCalled();
    });
});
