// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key) => key, listenForLangChanged: () => () => {} }));

vi.mock('../../../src/shared/services/Action.js', async (importOriginal) => ({ ...await importOriginal(), get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn() }));

import { get as apiGet, post, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import siteTemplates from '../../../src/domains/pages/entity/SiteTemplatesSlice.js';
import templatePreview from '../../../src/domains/pages/entity/TemplatePreviewSlice.js';
import { showTemplatePage, workOnTemplate } from '../../../src/domains/pages/control/SiteTemplateRequests.js';
import { removePageTemplate } from '../../../src/domains/pages/control/NewPageRequests.js';
import { newPageOpened } from '../../../src/domains/pages/entity/NewPageSlice.js';
import media from '../../../src/domains/media/entity/MediaSlice.js';
import { loadLibrary, uploadToLibrary } from '../../../src/domains/media/control/MediaRequests.js';
import { pickMedia } from '../../../src/domains/media/boundary/MediaPicker.js';
import { publishCheckDialog } from '../../../src/domains/accessibility/boundary/PublishCheckDialog.js';
import { loadPageReview } from '../../../src/domains/review/control/ReviewRequests.js';
import { reasonTyped, rejectOpened } from '../../../src/domains/review/entity/ReviewSlice.js';
import '../../../src/domains/review/boundary/PageReview.js';
import '../../../src/domains/settings/boundary/ServerVersion.js';
import '../../../src/domains/auth/boundary/InvitePage.js';
import '../../../src/domains/auth/boundary/UserMenu.js';
import '../../../src/AdminRoot.js';

/** An answer of the server that says no. */
const refused = (status, code = null) => Object.assign(new Error(`status ${status}`), { response: { status, data: { code } } });
const SERVER_ERROR = refused(500);
const NOT_SIGNED_IN = refused(401);
/** Too many requests in a short time: says nothing about the link or the person. */
const TOO_MANY = refused(429);
const OFFLINE = new Error('Network Error');
const LOAD_FAILED = { code: null, details: {}, cancelled: false, fallbackKey: 'errors.load' };

const run = (reducer, ...actions) => actions.reduce(reducer, undefined);

function mount(tag) {
    const element = document.createElement(tag);
    document.body.appendChild(element);
    return element;
}

beforeEach(() => {
    vi.resetAllMocks();
    apiGet.mockResolvedValue({ data: [] });
});

afterEach(() => {
    document.body.replaceChildren();
});

describe('the website templates', () => {
    it('canBeSavedAndEditedAgainAfterOneWasOpenedToWorkOn', () => {
        expect(run(siteTemplates, workOnTemplate.pending('w'), workOnTemplate.fulfilled({}, 'w')).saving).toBe(false);
    });

    it('forgetTheErrorOfAPageOfThePreviewOnceAnotherIsShown', () => {
        const failed = run(templatePreview, showTemplatePage.pending('p1', { path: '/a' }), showTemplatePage.rejected(null, 'p1', { path: '/a' }, LOAD_FAILED));
        expect(failed.error).toEqual(LOAD_FAILED);
        expect(templatePreview(failed, showTemplatePage.pending('p2', { path: '/' })).error).toBeNull();
    });

    it('ofOnePageSayWhenTheyCouldNotBeDeleted', async () => {
        store.dispatch(newPageOpened({ type: 'PAGE', menu: 'none' }));
        remove.mockRejectedValueOnce(SERVER_ERROR);
        await store.dispatch(removePageTemplate('t1'));
        expect(store.getState().newPage.error).toMatchObject({ fallbackKey: 'errors.generic' });
    });
});

describe('the media', () => {
    it('forgetThatTheyCouldNotBeLoadedOnceTheyAre', () => {
        const failed = run(media, loadLibrary.pending('l1'), loadLibrary.rejected(null, 'l1', undefined, LOAD_FAILED));
        expect(failed.loadError).toEqual(LOAD_FAILED);
        expect(media(failed, loadLibrary.pending('l2')).loadError).toBeNull();
    });

    it('keepWhyAFileDidNotComeInWhenTheyAreLoadedAgain', () => {
        const uploaded = run(media, uploadToLibrary.pending('u', []), uploadToLibrary.fulfilled({ count: 0, errors: [{ name: 'x.exe' }] }, 'u', []),
            loadLibrary.pending('l'), loadLibrary.fulfilled([], 'l'));
        expect(uploaded.errors).toEqual([{ name: 'x.exe' }]);
    });

    it('sayInTheChoiceThatTheyCouldNotBeLoadedInsteadOfThatThereAreNone', async () => {
        apiGet.mockRejectedValue(SERVER_ERROR);
        pickMedia({ language: 'de' });
        expect((await screen.findByRole('alert')).textContent).toContain('errors.load');
        expect(screen.queryByText('media.empty')).toBeNull();
        await userEvent.click(screen.getByRole('button', { name: 'common.cancel' }));
    });
});

describe('the check before publishing', () => {
    it('saysWhenAWordCouldNotBeIgnored', async () => {
        const hint = { rule: 'linkVague', blockId: 'b1', values: { word: 'hier' } };
        post.mockRejectedValue(SERVER_ERROR);
        publishCheckDialog([{ view: 'de', hints: [hint] }]);
        await userEvent.click(screen.getByRole('button', { name: /accessibility\.ignore/ }));
        expect((await screen.findByRole('alert')).textContent).toContain('errors.generic');
        await userEvent.click(screen.getByRole('button', { name: 'accessibility.back' }));
    });
});

describe('sending a page back', () => {
    it('saysInTheDialogWhyItDidNotWork', async () => {
        store.dispatch(loadPageReview.pending('r', 'p1'));
        store.dispatch(loadPageReview.fulfilled({ enabled: true, reviewer: true, mayPublish: true, waiting: { by: 'Ben', at: '2026-12-01T10:00:00Z' } }, 'r', 'p1'));
        store.dispatch(rejectOpened());
        store.dispatch(reasonTyped('Bitte das Datum prüfen'));
        mount('cayu-page-review');
        post.mockRejectedValue(refused(409, 'review.notWaiting'));
        const dialog = await screen.findByRole('dialog');
        await userEvent.click(screen.getByRole('button', { name: 'review.reject' }));
        const alert = await screen.findByRole('alert');
        expect(dialog.contains(alert)).toBe(true);
    });
});

describe('the card of the version', () => {
    it('saysThatItCouldNotBeLoaded', async () => {
        apiGet.mockRejectedValue(SERVER_ERROR);
        mount('cayu-server-version');
        expect((await screen.findByRole('alert')).textContent).toContain('settings.version.loadFailed');
    });
});

describe('a link of an invitation', () => {
    it.each([['offline', OFFLINE], ['a server error', SERVER_ERROR], ['too many requests', TOO_MANY]])('isNotCalledInvalidAt %s', async (_name, trouble) => {
        apiGet.mockRejectedValue(trouble);
        mount('cayu-invite-page');
        expect(await screen.findByRole('heading', { name: 'auth.unreachableTitle' })).toBeTruthy();
        expect(screen.queryByText('auth.inviteInvalidTitle')).toBeNull();
    });

    it('isCalledInvalidWhenTheServerSaysSo', async () => {
        apiGet.mockRejectedValue(refused(404, 'auth.inviteInvalid'));
        mount('cayu-invite-page');
        expect(await screen.findByRole('heading', { name: 'auth.inviteInvalidTitle' })).toBeTruthy();
    });
});

describe('the start of the admin', () => {
    /** The status is there, who is signed in answers with an error. */
    const meAnswers = (error) => apiGet.mockImplementation(async (url) => {
        if (url === '/api/auth/me') {
            throw error;
        }
        return { data: { setupRequired: false } };
    });

    it.each([['offline', OFFLINE], ['a server error', SERVER_ERROR]])('doesNotAskToSignInAt %s', async (_name, trouble) => {
        meAnswers(trouble);
        mount('cayu-admin-root');
        expect(await screen.findByRole('heading', { name: 'auth.unreachableTitle' })).toBeTruthy();
        expect(document.querySelector('cayu-login-page')).toBeNull();
    });

    it('asksToSignInWhenNobodyIs', async () => {
        meAnswers(NOT_SIGNED_IN);
        mount('cayu-admin-root');
        await waitFor(() => expect(document.querySelector('cayu-login-page')).toBeTruthy());
    });
});

describe('signing out', () => {
    it('saysWhenItDidNotWork', async () => {
        post.mockRejectedValue(OFFLINE);
        mount('cayu-user-menu');
        await userEvent.click(screen.getByRole('button'));
        await userEvent.click(screen.getByRole('menuitem', { name: /auth\.signOut/ }));
        expect((await screen.findByRole('alert')).textContent).toContain('auth.signOutFailed');
    });
});
