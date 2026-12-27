// @vitest-environment happy-dom
import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/App.js', () => ({ get: (key) => key }));

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { blockOf } from '../../../src/domains/editor/entity/EditorDraft.js';
import { blockValueChanged } from '../../../src/domains/editor/entity/EditorSlice.js';
import { openEditor } from '../../../src/domains/editor/control/EditorRequests.js';
import { loadVersions, publishDraft, restoreVersion } from '../../../src/domains/editor/control/EditorPageRequests.js';
import { hasUnsaved, saveNow } from '../../../src/domains/editor/control/EditorSaving.js';
import { publish } from '../../../src/domains/editor/boundary/EditorPublishing.js';

const TEXT = { type: 'text', fields: { text: { kind: 'text', translatable: true } } };
const SITE = { defaultLanguage: 'de', languages: ['de'], easyLanguages: [] };
/** The versions of the pages on the server: each page its own, so an answer of the other one is noticed. */
const VERSION = { p1: 1, p2: 20 };

const page = (id, text = 'Alt') => ({ id, status: 'DRAFT', unpublishedChanges: false, version: VERSION[id], postDate: null,
    views: { de: { published: false, missing: [] } }, translations: { de: { slug: id, title: `Seite ${id}`, description: null } },
    content: { blocks: [{ id: 'b1', type: 'text', data: { text: { de: text } } }] } });
const footer = () => ({ footer: { blocks: [{ id: 'footer-text', type: 'text', data: { text: { de: 'Hallo' } } }], legal: { imprint: null, privacy: null } }, changed: false });

const editor = () => store.getState().editor;
const text = () => blockOf(editor().page, 'b1').data.text.de;
const typeInPage = (value) => store.dispatch(blockValueChanged({ blockId: 'b1', path: 'text', value }));
const typeInFooter = (value) => store.dispatch(blockValueChanged({ blockId: 'footer-text', path: 'text', value }));
const open = (pageId) => store.dispatch(openEditor({ pageId, askedView: null }));
const savesOf = (address) => put.mock.calls.filter(([url]) => url === address).map(([, body]) => body);

/** An answer that comes when the test says so. */
function late() {
    const answer = {};
    answer.promise = new Promise((resolve, reject) => Object.assign(answer, { resolve, reject }));
    return answer;
}

/** The server saves what comes: one version more. */
const saves = (url, body) => (url === '/api/admin/footer'
    ? { data: { ...footer(), changed: true } }
    : { data: { ...page(url.split('/').pop()), content: body.content, version: body.version + 1 } });

beforeEach(async () => {
    vi.clearAllMocks();
    apiGet.mockImplementation(async (url) => ({ data: url.startsWith('/api/admin/editor/') ? { page: page(url.split('/').pop()), site: SITE,
        homePage: { pageId: null }, pages: [], components: [TEXT], footerComponents: [TEXT], icons: {}, forms: [], media: [], addresses: [], extensionBlocks: [],
        footer: footer(), events: [], eventCategories: [], eventScope: {}, ai: { enabled: false }, review: null } : [] }));
    put.mockImplementation(async (url, body) => saves(url, body));
    post.mockResolvedValue({ data: {} });
    await open('p1');
});

describe('two pages opened one after the other', () => {
    it('showsTheReviewStateOfThePageOpenNow', async () => {
        const [first, second] = [late(), late()];
        const answer = apiGet.getMockImplementation();
        const reviewed = async (url, by) => ({ data: { ...(await answer(url)).data, review: { enabled: true, waiting: { by } } } });
        apiGet.mockImplementation(async (url) => {
            if (url.endsWith('/p1')) {
                await first.promise;
                return reviewed(url, 'Ben');
            }
            await second.promise;
            return reviewed(url, 'Ada');
        });
        const opening = [open('p1'), open('p2')];
        second.resolve();
        await opening[1];
        // the page left is answered last
        first.resolve();
        await opening[0];
        expect(editor().page.id).toBe('p2');
        expect(store.getState().review.page.waiting.by).toBe('Ada');
    });
});

describe('leaving a page while it is being saved', () => {
    it('theAnswerDoesNotReachThePageOpenNow', async () => {
        typeInPage('Neu');
        const answer = late();
        put.mockReturnValueOnce(answer.promise);
        const saving = saveNow();
        await vi.waitFor(() => expect(put).toHaveBeenCalledTimes(1));
        const opening = open('p2');
        answer.resolve({ data: { ...page('p1', 'Neu'), version: 2 } });
        await Promise.all([saving, opening]);
        expect(editor()).toMatchObject({ page: { id: 'p2', version: VERSION.p2 }, status: 'saved', dirty: false });
    });

    it('whatWasTypedMeanwhileIsSavedToo', async () => {
        typeInPage('Eins');
        const answer = late();
        put.mockReturnValueOnce(answer.promise);
        const first = saveNow();
        await vi.waitFor(() => expect(put).toHaveBeenCalledTimes(1));
        typeInPage('Zwei');
        typeInFooter('Unten');
        const second = saveNow();
        const opening = open('p2');
        answer.resolve({ data: { ...page('p1', 'Eins'), version: 2 } });
        await Promise.all([first, second, opening]);
        const [, last] = savesOf('/api/admin/pages/p1');
        // with the version of the save before, else the server refuses it
        expect(last).toMatchObject({ version: 2, content: { blocks: [{ data: { text: { de: 'Zwei' } } }] } });
        expect(savesOf('/api/admin/footer')).toMatchObject([{ blocks: [{ data: { text: { de: 'Unten' } } }] }]);
        expect(savesOf('/api/admin/pages/p2')).toEqual([]);
        expect(editor()).toMatchObject({ page: { id: 'p2', version: VERSION.p2 }, dirty: false, footerDirty: false });
    });

    it('openedAgainItIsReadOnlyAfterItWasSaved', async () => {
        typeInPage('Neu');
        const answer = late();
        put.mockReturnValueOnce(answer.promise);
        const saving = saveNow();
        apiGet.mockClear();
        const opening = open('p1');
        await vi.waitFor(() => expect(put).toHaveBeenCalledTimes(1));
        expect(apiGet).not.toHaveBeenCalled();
        answer.resolve({ data: { ...page('p1', 'Neu'), version: 2 } });
        await Promise.all([saving, opening]);
        expect(apiGet).toHaveBeenCalledWith('/api/admin/editor/p1');
    });

    it('saysWhenItsLastChangesCouldNotBeSaved', async () => {
        typeInPage('Neu');
        const answer = late();
        put.mockReturnValueOnce(answer.promise);
        const saving = saveNow();
        const opening = open('p2');
        await vi.waitFor(() => expect(put).toHaveBeenCalledTimes(1));
        answer.reject(new Error('offline'));
        await Promise.all([saving, opening]);
        expect(editor()).toMatchObject({ page: { id: 'p2' }, dirty: false, status: 'saved',
            error: { fallbackKey: 'editor.leftNotSaved', details: { title: 'Seite p1' } } });
    });
});

describe('an answer about another page', () => {
    it('changesNothingHere', async () => {
        const answers = { open: late(), publish: late(), restore: late(), versions: late() };
        post.mockReturnValueOnce(answers.publish.promise).mockReturnValueOnce(answers.restore.promise);
        const requests = [store.dispatch(publishDraft('p1')), store.dispatch(restoreVersion({ pageId: 'p1', revisionId: 'r1' }))];
        apiGet.mockReturnValueOnce(answers.versions.promise);
        requests.push(store.dispatch(loadVersions('p1')));
        apiGet.mockReturnValueOnce(answers.open.promise);
        const opening = open('p1');
        await vi.waitFor(() => expect(apiGet).toHaveBeenLastCalledWith('/api/admin/editor/p1'));
        await open('p2');

        answers.publish.resolve({ data: { ...page('p1'), status: 'PUBLISHED', version: 9 } });
        answers.restore.resolve({ data: page('p1', 'Früher') });
        answers.versions.resolve({ data: [{ id: 'r1' }] });
        answers.open.resolve({ data: { ...(await apiGet('/api/admin/editor/p1')).data } });
        await Promise.all([...requests, opening]);
        expect(editor()).toMatchObject({ pageId: 'p2', page: { id: 'p2', status: 'DRAFT', version: VERSION.p2 }, revisions: null });
        expect(text()).toBe('Alt');
    });
});

describe('page and footer are saved side by side', () => {
    it.each([
        ['the page', '/api/admin/pages/p1', { dirty: true, footerDirty: false }],
        ['the footer', '/api/admin/footer', { dirty: false, footerDirty: true }],
    ])('stays „not saved“ and is not published when only %s failed', async (_, refused, unsaved) => {
        typeInPage('Neu');
        typeInFooter('Unten');
        // the one that fails answers first, the other one after it
        put.mockImplementation(async (url, body) => {
            if (url === refused) {
                throw new Error('offline');
            }
            await new Promise(resolve => { setTimeout(resolve); });
            return saves(url, body);
        });
        expect(await saveNow()).toBe(false);
        expect(editor()).toMatchObject({ status: 'error', error: { fromSave: expect.anything() }, ...unsaved });
        expect(hasUnsaved()).toBe(true);

        await publish();
        expect(post).not.toHaveBeenCalled();

        // the next save works: said, and nothing left
        put.mockImplementation(async (url, body) => saves(url, body));
        expect(await saveNow()).toBe(true);
        expect(editor()).toMatchObject({ status: 'saved', error: null, dirty: false, footerDirty: false });
        expect(hasUnsaved()).toBe(false);
    });
});
