import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import reducer, { CHOOSABLE_ROLES, areaChoices, areaNames, areaToggled, areasClosed, canHandOverTo, inviteDraftChanged, inviteUrl, linkCopied, loginKinds, ownerOfOthers, selectUsers,
    choosesReviewer, mailAddressTyped, mailDialogClosed, mailDialogOpened, reviewerMessage } from '../../../src/domains/users/entity/UsersSlice.js';
import { changeRole, handOverOwner, inviteUser, loadAreaMenu, loadUsers, openAreas, removeUser, saveAreas, changeReviewer, saveMail } from '../../../src/domains/users/control/UsersRequests.js';

/** Ada signs in on two devices, Ben has not yet followed his invitation. */
const ADA_DEVICES = 2;

const ADA = { id: 'u1', name: 'Ada', role: 'ADMIN', passkeys: ADA_DEVICES, password: false, me: true };
/** Until when an open invitation is valid. */
const UNTIL = '2026-12-20T10:00:00Z';
const BEN = { id: 'u2', name: 'Ben', role: 'EDITOR', passkeys: 0, password: false };

describe('UsersSlice', () => {
    const loaded = reducer(reducer(undefined, loadUsers.pending('l1')), loadUsers.fulfilled([ADA, BEN], 'l1'));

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
        // invited, not come yet: open while the link works, else expired (ticket #3)
        expect(loginKinds({ ...BEN, inviteUntil: UNTIL })).toEqual({ pending: true, expired: false, newLink: false, devices: false, password: false, oidc: false });
        expect(loginKinds(BEN)).toEqual({ pending: false, expired: true, newLink: false, devices: false, password: false, oidc: false });
        expect(loginKinds(ADA)).toEqual({ pending: false, expired: false, newLink: false, devices: true, password: false, oidc: false });
        // signs in already: an open link is one for another device, no link is nothing to say
        expect(loginKinds({ ...ADA, inviteUntil: UNTIL })).toEqual({ pending: false, expired: false, newLink: true, devices: true, password: false, oidc: false });
        expect(loginKinds({ ...BEN, password: true })).toEqual({ pending: false, expired: false, newLink: false, devices: false, password: true, oidc: false });
        // connected only with the login of the school: signs in, the invitation is used — not "expired" (bug of 16.12.)
        expect(loginKinds({ ...BEN, oidc: true })).toEqual({ pending: false, expired: false, newLink: false, devices: false, password: false, oidc: true });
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

    it('choosesTheAreasOfAnEditorFromTheMainMenu', async () => {
        // a page entry, a sub-entry and a link elsewhere (no pages below it: no area)
        const menu = [{ pageId: 'p1', level: 0 }, { pageId: 'p2', level: 1 }, { url: 'https://example.org', level: 0 }];
        apiGet.mockResolvedValueOnce({ data: menu });
        await store.dispatch(openAreas({ ...BEN, areas: ['p1'] }));
        expect(areaChoices(store.getState().users.areas.menu).map(entry => entry.pageId)).toEqual(['p1', 'p2']);
        store.dispatch(areaToggled('p2'));
        store.dispatch(areaToggled('p1'));
        put.mockResolvedValue({ data: {} });
        await store.dispatch(saveAreas());
        expect(put).toHaveBeenCalledWith('/api/admin/users/u2/areas', { pages: ['p2'] });
        expect(store.getState().users).toMatchObject({ areas: null, message: { key: 'users.areasChanged' } });
    });

    it('keepsTheAreasOpenWhenRefusedAndClosesThemOnCancel', async () => {
        apiGet.mockResolvedValueOnce({ data: [] });
        await store.dispatch(openAreas({ ...BEN, areas: [] }));
        put.mockRejectedValue(new Error('refused'));
        await store.dispatch(saveAreas());
        expect(store.getState().users.areas.saving).toBe(false);
        store.dispatch(areasClosed());
        expect(store.getState().users.areas).toBeNull();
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

describe('areaNames', () => {
    const MENU = [{ pageId: 'p1', labels: { de: 'Aktuelles' } }, { pageId: null, url: 'https://example.org', labels: { de: 'Extern' } },
        { pageId: 'p2', labels: { de: 'Schulleben' } }];

    it('namesTheAreasInTheOrderOfTheMenu', () => {
        const menu = reducer(undefined, loadAreaMenu.fulfilled(MENU, 'm1')).menu;
        expect(areaNames(menu, ['p2', 'p1'])).toEqual(['Aktuelles', 'Schulleben']);
        // an area no longer in the menu has no name — the list then only counts
        expect(areaNames(menu, ['gone'])).toEqual([]);
        // not loaded is not the same as an empty menu: the list must not say that the areas are gone
        expect(reducer(undefined, loadAreaMenu.rejected(null, 'm2')).menu).toBeNull();
    });

    it('opensTheDialogWithoutAnAreaThatLeftTheMenu', () => {
        // it could not be unticked: the person would stay limited to it, and the server refuses a page that is gone
        const opened = reducer(undefined, openAreas.fulfilled({ user: { ...BEN, areas: ['p1', 'gone'] }, menu: MENU }, 'a1'));
        expect(opened.areas.pages).toEqual(['p1']);
    });
});

describe('mail address and review of people (ticket #8)', () => {
    it('opensTheDialogWithTheAddressAsItIs', () => {
        let state = reducer(undefined, mailDialogOpened({ ...BEN, mail: 'ben@example.org' }));
        expect(state.mail.address).toBe('ben@example.org');
        state = reducer(state, mailAddressTyped(''));
        expect(state.mail.address).toBe('');
        expect(reducer(state, mailDialogClosed()).mail).toBeNull();
        expect(reducer(undefined, mailDialogOpened(BEN)).mail.address).toBe('');
    });

    it('closesTheDialogOnlyWhenSaved', () => {
        let state = reducer(undefined, mailDialogOpened(BEN));
        state = reducer(state, saveMail.pending('m1'));
        expect(state.mail.saving).toBe(true);
        state = reducer(state, saveMail.rejected(null, 'm1', undefined, { code: 'users.mail' }));
        expect(state.mail.saving).toBe(false);
        expect(state.error.code).toBe('users.mail');
        state = reducer(state, saveMail.fulfilled({ name: 'Ben' }, 'm2'));
        expect(state.mail).toBeNull();
        expect(state.message).toEqual({ key: 'users.mailChanged', values: { name: 'Ben' } });
    });

    it('saysWhetherAPersonReviews', () => {
        const state = reducer(undefined, changeReviewer.fulfilled({ name: 'Ben', reviewer: true }, 'v1', { user: BEN, reviewer: true }));
        expect(state.message.key).toBe(reviewerMessage(true));
        expect(reviewerMessage(false)).toBe('users.reviewerOff');
    });

    it('offersReviewOnlyToTheEditorialTeam', () => {
        expect(choosesReviewer(BEN)).toBe(true);
        expect(choosesReviewer(ADA)).toBe(false);
    });
});

describe('UsersSlice: categories of dates (ticket #32)', () => {
    const SPORT = { id: 'c1', names: { de: 'Sport' } };
    const CARL = { ...BEN, id: 'u3', name: 'Carl', eventCategories: ['c1', 'gone'] };

    it('namesTheChosenCategoriesAndKeepsTheChoiceInTheStore', async () => {
        const { dateCategoriesClosed, dateCategoriesOpened, dateCategoryToggled, dateCategoryNames } = await import('../../../src/domains/users/entity/UsersSlice.js');
        const { loadDateCategories, saveDateCategories } = await import('../../../src/domains/users/control/UsersRequests.js');
        let state = reducer(undefined, loadDateCategories.fulfilled([SPORT], 'c'));
        expect(dateCategoryNames(state.categories, CARL.eventCategories)).toEqual(['Sport']);
        // a deleted category could not be unticked: it does not stay in the choice
        state = reducer(state, dateCategoriesOpened(CARL));
        expect(state.dateCategories.chosen).toEqual(['c1']);
        state = reducer(state, dateCategoryToggled('c2'));
        expect(state.dateCategories.chosen).toEqual(['c1', 'c2']);
        state = reducer(state, dateCategoryToggled('c1'));
        expect(state.dateCategories.chosen).toEqual(['c2']);
        const refused = reducer(reducer(state, saveDateCategories.pending('s')), saveDateCategories.rejected(null, 's', undefined, { code: 'users.categoryUnknown' }));
        expect(refused.dateCategories.saving).toBe(false);
        expect(reducer(state, saveDateCategories.fulfilled({ name: 'Carl' }, 's')).message.key).toBe('users.dateCategoriesChanged');
        expect(reducer(state, dateCategoriesClosed()).dateCategories).toBeNull();
        // not loaded is not the same as none: nothing is taken out of the choice
        const notLoaded = reducer(state, loadDateCategories.rejected(null, 'c'));
        expect(notLoaded.categories).toBeNull();
        expect(reducer(notLoaded, dateCategoriesOpened(CARL)).dateCategories.chosen).toEqual(CARL.eventCategories);
    });

    it('sendsTheChosenCategories', async () => {
        const { dateCategoriesOpened } = await import('../../../src/domains/users/entity/UsersSlice.js');
        const { loadDateCategories, saveDateCategories } = await import('../../../src/domains/users/control/UsersRequests.js');
        put.mockResolvedValue({ data: {} });
        apiGet.mockResolvedValue({ data: [] });
        store.dispatch(loadDateCategories.fulfilled([SPORT], 'c'));
        store.dispatch(dateCategoriesOpened({ ...CARL, eventCategories: ['c1'] }));
        await store.dispatch(saveDateCategories());
        expect(put).toHaveBeenCalledWith('/api/admin/users/u3/event-categories', { categories: ['c1'] });
        put.mockRejectedValueOnce({});
        store.dispatch(dateCategoriesOpened({ ...CARL, eventCategories: [] }));
        expect((await store.dispatch(saveDateCategories())).type).toMatch(/rejected$/);
    });
});
