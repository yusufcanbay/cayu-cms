import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.response?.data?.code ?? null, details: err?.response?.data?.details ?? {},
        cancelled: false, fallbackKey }) }));

import { put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { showsOidcSwitch, signInWayToggled } from '../../../src/domains/users/entity/SignInWaysSlice.js';
import sessionReducer from '../../../src/domains/auth/entity/SessionSlice.js';
import { openSignInWays, saveSignInWays } from '../../../src/domains/users/control/SignInWaysRequests.js';
import { passwordOffered } from '../../../src/shared/session.js';

/** Two people who would have no way in left — the server names them when switching off is refused. */
const BLOCKED = { response: { data: { code: 'auth.signInWaysBlocked', details: { names: 'Ada, Ben' } } } };
const BOTH_ON = { password: true, oidc: true };

describe('SignInWaysSlice', () => {
    it('savesBothSwitchesFromTheDraft', () => {
        let state = reducer(undefined, openSignInWays.fulfilled(BOTH_ON, 'o1'));
        expect(state.loading).toBe(false);
        state = reducer(state, signInWayToggled({ way: 'password', allowed: false }));
        // the other switch is left as it was
        expect(state.draft).toEqual({ password: false, oidc: true });
        state = reducer(state, saveSignInWays.pending('s1'));
        expect(state.saving).toBe(true);
        state = reducer(state, saveSignInWays.fulfilled({ password: false, oidc: true }, 's1'));
        expect(state.saving).toBe(false);
        expect(state.draft).toEqual({ password: false, oidc: true });
        expect(state.message).toBe('users.signInWays.saved');
    });

    it('showsTheLoginSwitchOnlyWhileALoginIsSetUp', () => {
        expect(showsOidcSwitch({ saved: null })).toBe(false);
        expect(showsOidcSwitch({ saved: { source: 'none' } })).toBe(false);
        expect(showsOidcSwitch({ saved: { source: 'admin' } })).toBe(true);
        expect(showsOidcSwitch({ saved: { source: 'installation' } })).toBe(true);
    });

    it('keepsTheNamesOfARefusalAndForgetsThemWhenToggledAgain', async () => {
        put.mockRejectedValueOnce(BLOCKED);
        store.dispatch(openSignInWays.fulfilled(BOTH_ON, 'o2'));
        store.dispatch(signInWayToggled({ way: 'oidc', allowed: false }));
        await store.dispatch(saveSignInWays());
        expect(put).toHaveBeenCalledWith('/api/admin/sign-in/ways', { password: true, oidc: false });
        const { error, saving, message } = store.getState().signInWays;
        expect(saving).toBe(false);
        expect(message).toBe(null);
        expect(error.code).toBe('auth.signInWaysBlocked');
        expect(error.details.names).toBe('Ada, Ben');
        // nothing saved: password + code still offered in the rest of the admin
        expect(passwordOffered()).toBe(true);
        store.dispatch(signInWayToggled({ way: 'oidc', allowed: true }));
        expect(store.getState().signInWays.error).toBe(null);
    });
});

describe('session: password + code offered', () => {
    it('followsTheSavedSwitch', () => {
        let state = sessionReducer(undefined, { type: 'init' });
        expect(state.status.passwordSignIn).toBe(true);
        state = sessionReducer(state, saveSignInWays.fulfilled({ password: false, oidc: true }, 's2'));
        expect(state.status.passwordSignIn).toBe(false);
        state = sessionReducer(state, saveSignInWays.fulfilled(BOTH_ON, 's3'));
        expect(state.status.passwordSignIn).toBe(true);
    });

    it('isOfferedUnlessTheServerSaysOtherwise', async () => {
        put.mockResolvedValueOnce({ data: { password: false, oidc: true } });
        store.dispatch(openSignInWays.fulfilled(BOTH_ON, 'o3'));
        store.dispatch(signInWayToggled({ way: 'password', allowed: false }));
        await store.dispatch(saveSignInWays());
        expect(passwordOffered()).toBe(false);
    });
});
