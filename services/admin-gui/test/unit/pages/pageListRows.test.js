// @vitest-environment happy-dom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { screen, waitFor } from '@testing-library/dom';
import userEvent from '@testing-library/user-event';

vi.mock('../../../src/App.js', () => ({ get: (key, values) => (values?.title ? `${key} ${values.title}` : key), listenForLangChanged: () => () => {} }));

vi.mock('../../../src/shared/services/Action.js', async (importOriginal) => ({ ...await importOriginal(), get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn() }));

import { get as apiGet, post } from '../../../src/shared/services/Action.js';
import '../../../src/domains/pages/boundary/PagesPage.js';

const pageOf = (id, title, status) => ({ id, type: 'PAGE', status, unpublishedChanges: false, translations: { de: { title, slug: id } }, views: {} });
const ONLINE = pageOf('p1', 'Start', 'PUBLISHED');
const DRAFT = pageOf('p2', 'Neu', 'DRAFT');

/** What the server says about the four-eyes principle and the person. */
const OFF = { enabled: false, reviewer: false, waiting: [] };
const EDITOR = { enabled: true, reviewer: false, waiting: [] };
const REVIEWER = { enabled: true, reviewer: true, waiting: [] };

const button = (action, page) => screen.queryByRole('button', { name: `pages.actions.${action} ${page.translations.de.title}` });

/** The page list as this person sees it, everything loaded. */
async function listFor(review) {
    apiGet.mockImplementation(async (url) => {
        const answers = { '/api/admin/pages': [ONLINE, DRAFT], '/api/admin/settings/site': { defaultLanguage: 'de', languages: ['de'], easyLanguages: [] },
            '/api/admin/settings/home-page': { pageId: 'p1' }, '/api/admin/review': review };
        return { data: answers[url] ?? [] };
    });
    document.body.appendChild(document.createElement('cayu-pages-page'));
    await screen.findByText('Neu');
}

beforeEach(() => vi.clearAllMocks());
afterEach(() => document.body.replaceChildren());

describe('the buttons of a row', () => {
    it('leaveOutWhatOnlyReviewersMayDo', async () => {
        await listFor(EDITOR);
        await waitFor(() => expect(button('publish', DRAFT)).toBeNull());
        expect(button('publish', ONLINE)).toBeNull();
        expect(button('unpublish', ONLINE)).toBeNull();
        // a page on the website is taken from it by deleting; a draft is nobody else's business
        expect(button('delete', ONLINE)).toBeNull();
        expect(button('delete', DRAFT)).toBeTruthy();
    });

    it.each([['a reviewer', REVIEWER], ['everybody while the principle is off', OFF]])('areAllThereFor %s', async (_name, review) => {
        await listFor(review);
        await waitFor(() => expect(button('publish', ONLINE)).toBeTruthy());
        for (const action of ['publish', 'delete']) {
            expect(button(action, ONLINE)).toBeTruthy();
            expect(button(action, DRAFT)).toBeTruthy();
        }
        expect(button('unpublish', ONLINE)).toBeTruthy();
    });

    it('sendADoubleClickOnlyOnceAndWorkAgainAfterwards', async () => {
        await listFor(OFF);
        let answer;
        post.mockReturnValue(new Promise((resolve) => { answer = resolve; }));
        await userEvent.dblClick(button('publish', DRAFT));
        expect(post).toHaveBeenCalledTimes(1);
        answer({ data: {} });
        await waitFor(() => expect(button('publish', DRAFT).disabled).toBe(false));
    });

    it('workAgainAfterARefusal', async () => {
        await listFor(OFF);
        post.mockRejectedValue(new Error('down'));
        await userEvent.click(button('publish', DRAFT));
        expect(await screen.findByRole('alert')).toBeTruthy();
        expect(button('publish', DRAFT).disabled).toBe(false);
    });
});
