import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { CHOOSABLE_ROLES, canHandOverTo, inviteDraftChanged, inviteUrl, linkCopied, loginKinds, ownerOfOthers, selectUsers } from '../../../src/domains/users/entity/UsersSlice.js';
import { changeRole, handOverOwner, inviteUser, loadUsers, removeUser } from '../../../src/domains/users/control/UsersRequests.js';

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

describe('owner', () => {
    /** The owner Ola (signed in), another admin who can sign in, one with only an open invitation, an editor. */
    const OLA = { id: 'o1', name: 'Ola', role: 'ADMIN', owner: true, passkeys: 1, password: false, me: true };
    const ADMIN = { id: 'a1', name: 'Ali', role: 'ADMIN', owner: false, passkeys: 1, password: false };
    const INVITED_ADMIN = { id: 'a2', name: 'Ina', role: 'ADMIN', owner: false, passkeys: 0, password: false };
    const PASSWORD_ADMIN = { id: 'a3', name: 'Pia', role: 'ADMIN', owner: false, passkeys: 0, password: true };
    const EDITOR = { id: 'e1', name: 'Eda', role: 'EDITOR', owner: false, passkeys: 1, password: false };

    it('choosesOnlyAdminOrEditor', () => {
        expect(CHOOSABLE_ROLES).toEqual(['ADMIN', 'EDITOR']);
    });

    it('protectsTheOwnerOnlyFromOthers', () => {
        expect(ownerOfOthers({ ...OLA, me: false })).toBe(true);
        expect(ownerOfOthers(OLA)).toBe(false);
        expect(ownerOfOthers(ADMIN)).toBe(false);
    });

    it('handsOverOnlyFromTheOwnerToAnAdminWhoCanSignIn', () => {
        expect(canHandOverTo(true, ADMIN)).toBe(true);
        expect(canHandOverTo(true, PASSWORD_ADMIN)).toBe(true);
        expect(canHandOverTo(true, INVITED_ADMIN)).toBe(false);
        expect(canHandOverTo(true, EDITOR)).toBe(false);
        expect(canHandOverTo(true, OLA)).toBe(false);
        expect(canHandOverTo(false, ADMIN)).toBe(false);
    });

    it('saysWhoIsTheNewOwner', () => {
        const state = reducer(undefined, handOverOwner.fulfilled({ name: 'Ali' }, 'h1', ADMIN));
        expect(state.message).toEqual({ key: 'users.ownerHandedOver', values: { name: 'Ali' } });
    });

    it('showsTheRefusal', () => {
        const refusal = { code: 'users.owner', details: {}, cancelled: false, fallbackKey: 'errors.generic' };
        const state = reducer(undefined, handOverOwner.rejected(null, 'h2', ADMIN, refusal));
        expect(state.error).toEqual(refusal);
    });
});
