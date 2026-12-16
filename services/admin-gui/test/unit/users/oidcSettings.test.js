import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.response?.data?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { oidcDraftChanged, oidcSecretTyped } from '../../../src/domains/users/entity/OidcSettingsSlice.js';
import { oidcSourceKey, typedOidc } from '../../../src/domains/users/entity/OidcDraft.js';
import { checkOidc, openOidc, saveOidc } from '../../../src/domains/users/control/OidcSettingsRequests.js';

/** A login as the server sends it: set here, with a secret saved (never the secret itself). */
const SAVED = { issuer: 'https://login.example.org/realms/schule', clientId: 'cayu', name: 'Schul-Login', hasSecret: true, source: 'admin',
    redirectUri: 'https://schule.example.org/api/auth/oidc/callback' };

describe('OidcDraft', () => {
    it('trimsWhatIsTypedAndKeepsTheSavedSecretWhenEmpty', () => {
        const draft = { issuer: ' https://login.example.org ', clientId: ' cayu ', name: ' Schul-Login ' };
        expect(typedOidc(draft, '')).toEqual({ issuer: 'https://login.example.org', clientId: 'cayu', name: 'Schul-Login', secret: null });
        // a secret is taken as typed: spaces at its ends belong to it
        expect(typedOidc(draft, ' geheim ').secret).toBe(' geheim ');
    });

    it('saysWhereTheLoginComesFrom', () => {
        expect(oidcSourceKey('admin')).toBe('users.oidc.fromAdmin');
        expect(oidcSourceKey('installation')).toBe('users.oidc.fromInstallation');
        expect(oidcSourceKey('none')).toBe('users.oidc.none');
    });
});

describe('OidcSettingsSlice', () => {
    it('emptiesTheTypedSecretAfterSaving', () => {
        let state = reducer(undefined, openOidc.fulfilled(SAVED, 'o1'));
        state = reducer(state, oidcSecretTyped('neu'));
        state = reducer(state, oidcDraftChanged({ name: 'Login der Stadt' }));
        expect(state.draft.name).toBe('Login der Stadt');
        state = reducer(state, saveOidc.pending('s1'));
        expect(state.busy).toBe(true);
        state = reducer(state, saveOidc.fulfilled({ ...SAVED, name: 'Login der Stadt' }, 's1'));
        expect(state.secret).toBe('');
        expect(state.saved.name).toBe('Login der Stadt');
        expect(state.message).toBe('users.oidc.saved');
    });

    it('sendsTheDraftAndSaysWhyItWasRefused', async () => {
        put.mockRejectedValueOnce({ response: { data: { code: 'oidc.installation' } } });
        store.dispatch(openOidc.fulfilled(SAVED, 'o2'));
        store.dispatch(oidcSecretTyped(''));
        await store.dispatch(saveOidc());
        expect(put).toHaveBeenCalledWith('/api/admin/settings/oidc', { issuer: SAVED.issuer, clientId: 'cayu', name: 'Schul-Login', secret: null });
        const { busy, error } = store.getState().oidcSettings;
        expect(busy).toBe(false);
        expect(error.code).toBe('oidc.installation');
    });

    it('checksWhatIsTypedWithoutSavingIt', async () => {
        post.mockResolvedValueOnce({ data: { reachable: true } });
        store.dispatch(openOidc.fulfilled(SAVED, 'o3'));
        store.dispatch(oidcDraftChanged({ issuer: 'https://login.example.net' }));
        await store.dispatch(checkOidc());
        expect(post).toHaveBeenCalledWith('/api/admin/settings/oidc/test', { issuer: 'https://login.example.net', clientId: 'cayu', name: 'Schul-Login',
            secret: null });
        const { message, saved } = store.getState().oidcSettings;
        expect(message).toBe('users.oidc.reachable');
        expect(saved.issuer).toBe(SAVED.issuer);
    });
});
