import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.response?.data?.code ?? null, details: err?.response?.data?.details ?? {},
        cancelled: false, fallbackKey }) }));

import { put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { passkeyOnlyMessage, passkeyOnlyToggled } from '../../../src/domains/users/entity/PasskeyOnlySlice.js';
import sessionReducer from '../../../src/domains/auth/entity/SessionSlice.js';
import { openPasskeyOnly, savePasskeyOnly } from '../../../src/domains/users/control/PasskeyOnlyRequests.js';
import { passwordOffered } from '../../../src/shared/session.js';

/** Two people without a passkey — the server names them when switching on is refused. */
const BLOCKED = { response: { data: { code: 'auth.passkeyOnlyBlocked', details: { names: 'Ada, Ben' } } } };

describe('PasskeyOnlySlice', () => {
    it('savesTheSwitchFromTheDraft', () => {
        let state = reducer(undefined, openPasskeyOnly.fulfilled({ enabled: false }, 'o1'));
        expect(state.loading).toBe(false);
        state = reducer(state, passkeyOnlyToggled(true));
        expect(state.draft.enabled).toBe(true);
        state = reducer(state, savePasskeyOnly.pending('s1'));
        expect(state.saving).toBe(true);
        state = reducer(state, savePasskeyOnly.fulfilled({ enabled: true }, 's1'));
        expect(state.saving).toBe(false);
        expect(state.draft.enabled).toBe(true);
        expect(state.message).toBe('users.passkeyOnly.savedOn');
    });

    it('saysWhetherOnlyPasskeysCountNow', () => {
        expect(passkeyOnlyMessage(true)).toBe('users.passkeyOnly.savedOn');
        expect(passkeyOnlyMessage(false)).toBe('users.passkeyOnly.savedOff');
    });

    it('keepsTheNamesOfARefusalAndForgetsThemWhenToggledAgain', async () => {
        put.mockRejectedValueOnce(BLOCKED);
        store.dispatch(openPasskeyOnly.fulfilled({ enabled: false }, 'o2'));
        store.dispatch(passkeyOnlyToggled(true));
        await store.dispatch(savePasskeyOnly());
        expect(put).toHaveBeenCalledWith('/api/admin/sign-in/passkey-only', { enabled: true });
        const { error, saving, message } = store.getState().passkeyOnly;
        expect(saving).toBe(false);
        expect(message).toBe(null);
        expect(error.code).toBe('auth.passkeyOnlyBlocked');
        expect(error.details.names).toBe('Ada, Ben');
        // the switch stays off for the rest of the admin
        expect(passwordOffered()).toBe(true);
        store.dispatch(passkeyOnlyToggled(false));
        expect(store.getState().passkeyOnly.error).toBe(null);
    });
});

describe('session: password + code offered', () => {
    it('followsTheSavedSwitch', () => {
        let state = sessionReducer(undefined, { type: 'init' });
        expect(state.status.passwordSignIn).toBe(true);
        state = sessionReducer(state, savePasskeyOnly.fulfilled({ enabled: true }, 's2'));
        expect(state.status.passwordSignIn).toBe(false);
        state = sessionReducer(state, savePasskeyOnly.fulfilled({ enabled: false }, 's3'));
        expect(state.status.passwordSignIn).toBe(true);
    });

    it('isOfferedUnlessTheServerSaysOtherwise', async () => {
        put.mockResolvedValueOnce({ data: { enabled: true } });
        store.dispatch(openPasskeyOnly.fulfilled({ enabled: false }, 'o3'));
        store.dispatch(passkeyOnlyToggled(true));
        await store.dispatch(savePasskeyOnly());
        expect(passwordOffered()).toBe(false);
    });
});
