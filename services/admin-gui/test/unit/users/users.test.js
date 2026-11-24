import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { inviteDraftChanged, inviteUrl, linkCopied, loginKinds, selectUsers } from '../../../src/domains/users/entity/UsersSlice.js';
import { changeRole, inviteUser, loadUsers, removeUser } from '../../../src/domains/users/control/UsersRequests.js';

/** Ada signs in on two devices, Ben has not yet followed his invitation. */
const ADA_DEVICES = 2;

const ADA = { id: 'u1', name: 'Ada', role: 'ADMIN', passkeys: ADA_DEVICES, password: false, me: true };
const BEN = { id: 'u2', name: 'Ben', role: 'EDITOR', passkeys: 0, password: false };

describe('UsersSlice', () => {
    const loaded = reducer(undefined, loadUsers.fulfilled([ADA, BEN], 'l1'));

    it('keepsThePeopleByIdInTheirOrder', () => {
        expect(selectUsers(loaded).map(user => user.name)).toEqual(['Ada', 'Ben']);
        expect(loaded.entities.u2).toEqual(BEN);
        expect(loaded.loading).toBe(false);
    });

    it('takesOnlyTheRemovedPersonOutAndForgetsTheLink', () => {
        let state = reducer(loaded, { type: 'x' });
        state = { ...state, link: { name: 'Ben', token: 't' } };
        state = reducer(state, removeUser.fulfilled({ id: 'u2', name: 'Ben' }, 'r1', BEN));
        expect(selectUsers(state)).toEqual([ADA]);
        expect(state).toMatchObject({ link: null, message: { key: 'users.removed', values: { name: 'Ben' } } });
    });

    it('startsANewDraftAfterInvitingAndKeepsItWhenRefused', () => {
        let state = reducer(loaded, inviteDraftChanged({ name: 'Cem', role: 'ADMIN' }));
        const refused = reducer(state, inviteUser.rejected(null, 'i1', undefined, { fallbackKey: 'errors.generic' }));
        expect(refused.draft).toEqual({ name: 'Cem', role: 'ADMIN' });
        state = reducer(state, inviteUser.fulfilled({ name: 'Cem', token: 'tok' }, 'i2'));
        expect(state).toMatchObject({ draft: { name: '', role: 'EDITOR' }, link: { name: 'Cem', token: 'tok' }, error: null });
        expect(reducer(state, linkCopied()).message.key).toBe('users.copied');
    });

    it('buildsTheLinkWithTheTokenAfterTheHashAndNamesHowOneSignsIn', () => {
        expect(inviteUrl('https://example.org', 'tok')).toBe('https://example.org/admin/invite#tok');
        expect(loginKinds(BEN)).toEqual({ pending: true, devices: false, password: false });
        expect(loginKinds(ADA)).toEqual({ pending: false, devices: true, password: false });
        expect(loginKinds({ ...BEN, password: true })).toEqual({ pending: false, devices: false, password: true });
    });
});

describe('UsersRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        post.mockReset();
        put.mockReset();
        apiGet.mockResolvedValue({ data: [ADA, BEN] });
    });

    it('invitesFromTheDraftAndLoadsTheListAgain', async () => {
        post.mockResolvedValue({ data: { user: { name: 'Cem' }, inviteToken: 'tok' } });
        store.dispatch(inviteDraftChanged({ name: '  Cem ', role: 'EDITOR' }));
        await store.dispatch(inviteUser());
        expect(post).toHaveBeenCalledWith('/api/admin/users', { name: 'Cem', role: 'EDITOR' });
        await vi.waitFor(() => expect(selectUsers(store.getState().users)).toHaveLength([ADA, BEN].length));
        expect(store.getState().users.link).toEqual({ name: 'Cem', token: 'tok' });
    });

    it('loadsTheListAgainAlsoWhenARoleChangeIsRefused', async () => {
        put.mockRejectedValue(new Error('last admin'));
        await store.dispatch(changeRole({ user: ADA, role: 'EDITOR' }));
        expect(apiGet).toHaveBeenCalledWith('/api/admin/users');
        expect(store.getState().users.error).toMatchObject({ fallbackKey: 'errors.generic' });
    });
});
