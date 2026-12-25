import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { blockOf, changeList, cropPaths, draftPages, entryIsEmpty, entryPath, formsWithoutConsent, missingViews, newTranslation, openingView, optionsBlock, postsOf, publishState,
    refusal, requiredPicture, revisionView } from '../../../src/domains/editor/entity/EditorDraft.js';
import { blockDropped, blockInserted, blockListChanged, blockMoved, blockOptionDragged, blockRemoved, blockShowChosen, blockValueChanged,
    editorRefused, entryAdded, entryRestored, mapCreated, mediaChosen, pageFieldTyped, panelClosed, panelOpened, postCreatedFor, revisionShown, translationChanged,
    viewAdded, viewChosen, viewRemoved, menuEntryChanged } from '../../../src/domains/editor/entity/EditorSlice.js';
import { openEditor, saveDraft } from '../../../src/domains/editor/control/EditorRequests.js';
import { discardChanges, moveMainMenuEntry, openMenuEntry, publishDraft, restoreVersion, saveMenuItems, unpublishOne } from '../../../src/domains/editor/control/EditorPageRequests.js';

/** A card component: a heading, cards with a picture (its section too) and a link, and a design option. */
const CARDS = {
    type: 'cards',
    fields: {
        heading: { kind: 'text', translatable: true },
        image: { kind: 'media' }, imageCropX: { kind: 'number' }, imageCropY: { kind: 'number' }, imageCropZoom: { kind: 'number' },
        items: { kind: 'list', fields: { title: { kind: 'text', translatable: true }, photo: { kind: 'media', required: true } } },
    },
    options: { columns: { kind: 'number' } },
};
const MAP = { type: 'map', fields: { map: { kind: 'media', accept: 'map' }, address: { kind: 'text' } } };
const SITE = { defaultLanguage: 'de', languages: ['de', 'en'], easyLanguages: [] };

const page = () => ({ id: 'p1', status: 'PUBLISHED', unpublishedChanges: false, version: 1, postDate: null,
    views: { de: { published: true, missing: [] } },
    translations: { de: { slug: 'start', title: 'Start', description: null } },
    content: { blocks: [{ id: 'b1', type: 'cards', data: { heading: { de: 'Hallo' }, items: [{ title: { de: 'A' } }, {}] } },
        { id: 'b2', type: 'map', data: { address: 'Musterweg 1' } }] } });

const answer = (data) => Promise.resolve({ data });
const editor = () => store.getState().editor;
const draft = () => editor().page;

/** The editor opened on the page, as the server has it. */
async function openThePage() {
    apiGet.mockImplementation((url) => {
        // everything the editor needs in one answer (ticket #47); no admin here: no footer
        const opened = { page: page(), site: SITE, homePage: { pageId: 'p1' }, pages: [], components: [CARDS, MAP], footerComponents: [], icons: {},
            forms: [], media: [], addresses: [], extensionBlocks: [], footer: null, events: [], eventCategories: [], eventScope: {}, ai: { enabled: false }, review: null };
        return answer(url === '/api/admin/editor/p1' ? opened : []);
    });
    await store.dispatch(openEditor({ pageId: 'p1', askedView: null }));
}

describe('EditorDraft', () => {
    it('namesTheFormsOnThePageThatDoNotAskForTheConsent', () => {
        const page = { content: { blocks: [{ id: 'b1', type: 'form', data: { form: 'f1' } }, { id: 'b2', type: 'form', data: { form: 'f2' } },
            { id: 'b3', type: 'text', data: {} }] } };
        const asks = { fields: [{ id: 'consent', type: 'consent' }] };
        const forms = [{ id: 'f1', name: 'Kontakt', definition: { fields: [{ id: 'a', type: 'text' }] } },
            { id: 'f2', name: 'Termin', definition: asks }, { id: 'f3', name: 'Nicht auf der Seite', definition: { fields: [] } }];
        expect(formsWithoutConsent(page, forms).map(form => form.name)).toEqual(['Kontakt']);
    });

    it('readsEntriesOfListsByTheirPath', () => {
        expect(entryPath('items[2]')).toEqual({ list: 'items', index: 2 });
        expect(entryIsEmpty({ title: { de: '' }, link: null })).toBe(true);
        expect(entryIsEmpty({ title: { de: 'A' } })).toBe(false);
    });

    it('changesAListUpDownRemoveAndAdd', () => {
        const block = { data: { items: ['a', 'b', 'c'] } };
        changeList(block, 'items', 'up', 1);
        expect(block.data.items).toEqual(['b', 'a', 'c']);
        changeList(block, 'items', 'down', 1);
        changeList(block, 'items', 'remove', 0);
        changeList(block, 'items', 'add');
        expect(block.data.items).toEqual(['c', 'a', {}]);
    });

    it('findsTheSectionOfAnImageAndTheRequiredPictureOfAnEntry', () => {
        expect(cropPaths(CARDS, 'image')).toEqual(['imageCropX', 'imageCropY', 'imageCropZoom']);
        expect(requiredPicture(CARDS, 'items')).toEqual({ name: 'photo', accept: 'image' });
    });

    it('writesOptionsIntoTheBlocksOptions', () => {
        const block = { id: 'b1', type: 'cards' };
        optionsBlock(block).data.columns = 3;
        expect(block.options).toEqual({ columns: 3 });
    });

    it('opensTheViewAskedForElseTheDefaultLanguage', () => {
        const two = { ...page(), translations: { de: {}, en: {} } };
        expect(openingView(two, SITE, 'en')).toBe('en');
        expect(openingView(two, SITE, 'fr')).toBe('de');
        expect(revisionView({ titles: { en: 'Start' } }, 'de', 'de')).toBe('en');
        expect(newTranslation(page(), 'de', 'en')).toEqual({ slug: 'start', title: 'Start', description: null });
        expect(newTranslation(page(), 'de', 'de-x-easy')).toEqual({ slug: null, title: 'Start', description: null });
    });

    it('marksDraftsAndNamesThePublishState', () => {
        const pages = [{ id: 'p1', status: 'DRAFT' }, { id: 'p2', status: 'DRAFT' }, { id: 'p3', status: 'PUBLISHED' }];
        expect([...draftPages(pages, page())]).toEqual(['p2']);
        expect(publishState({ status: 'DRAFT' })).toBe('draft');
        expect(publishState({ status: 'PUBLISHED', unpublishedChanges: true })).toBe('changed');
        expect(publishState({ status: 'PUBLISHED', unpublishedChanges: false })).toBe('online');
        const posts = postsOf([{ type: 'POST', postDate: '2026-01-01' }, { type: 'PAGE' }, { type: 'POST', postDate: '2026-02-01' }]);
        expect(posts.map(post => post.postDate)).toEqual(['2026-02-01', '2026-01-01']);
        expect(blockOf(page(), 'b2').type).toBe('map');
        expect(refusal('editor.address.stillShown', { pages: 'Start' }).details).toEqual({ pages: 'Start' });
    });
});

describe('EditorSlice', () => {
    beforeEach(async () => {
        vi.clearAllMocks();
        await openThePage();
    });

    it('opensThePageInItsDefaultLanguageSaved', () => {
        expect(editor()).toMatchObject({ loading: false, view: 'de', status: 'saved', dirty: false });
        expect(Object.keys(editor().schemas)).toEqual(['cards', 'map']);
    });

    it('marksEveryChangeOfTheDraftUnsaved', () => {
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Willkommen' }));
        expect(blockOf(draft(), 'b1').data.heading).toEqual({ de: 'Willkommen' });
        expect(editor()).toMatchObject({ dirty: true, status: 'unsaved' });
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'columns', value: 2, options: true }));
        store.dispatch(blockOptionDragged({ blockId: 'b1', name: 'width', value: 50 }));
        expect(blockOf(draft(), 'b1').options).toEqual({ columns: 2, width: 50 });
    });

    it('takesANewImageWithoutTheOldSection', () => {
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'imageCropZoom', value: 2 }));
        store.dispatch(mediaChosen({ blockId: 'b1', path: 'image', mediaId: 'm2' }));
        expect(blockOf(draft(), 'b1').data).toMatchObject({ image: 'm2' });
        expect(blockOf(draft(), 'b1').data.imageCropZoom).toBeUndefined();
        store.dispatch(mapCreated({ blockId: 'b2', path: 'map', mediaId: 'm3', lat: 52.5, lon: 13.4, address: 'Musterweg 1' }));
        expect(blockOf(draft(), 'b2').data).toMatchObject({ map: 'm3', lat: 52.5, lon: 13.4, mapAddress: 'Musterweg 1' });
    });

    it('changesListsAndComponents', () => {
        store.dispatch(blockListChanged({ blockId: 'b1', list: 'items', change: 'remove', index: 1 }));
        store.dispatch(entryAdded({ blockId: 'b1', list: 'items', entry: { photo: 'm1' } }));
        expect(blockOf(draft(), 'b1').data.items).toEqual([{ title: { de: 'A' } }, { photo: 'm1' }]);
        // a dialog of an entry cancelled: the entry as it was before
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'items[0].title', value: 'Getippt' }));
        store.dispatch(entryRestored({ blockId: 'b1', list: 'items', index: 0, entry: { title: { de: 'A' } } }));
        expect(blockOf(draft(), 'b1').data.items[0]).toEqual({ title: { de: 'A' } });

        store.dispatch(blockInserted({ position: 1, type: 'cards' }));
        expect(draft().content.blocks.map(block => block.id)).toEqual(['b1', 'b3', 'b2']);
        expect(editor().insertedId).toBe('b3');
        store.dispatch(blockMoved({ blockId: 'b3', delta: 1 }));
        store.dispatch(blockDropped({ blockId: 'b1', insertAt: 3 }));
        expect(draft().content.blocks.map(block => block.id)).toEqual(['b2', 'b3', 'b1']);

        store.dispatch(panelOpened({ panel: 'block', selectedId: 'b3' }));
        store.dispatch(blockRemoved({ blockId: 'b3' }));
        expect(editor()).toMatchObject({ panel: null, selectedId: null });
        store.dispatch(blockShowChosen({ blockId: 'b1', show: 'easy', all: 'all' }));
        expect(blockOf(draft(), 'b1').show).toBe('easy');
        store.dispatch(blockShowChosen({ blockId: 'b1', show: 'all', all: 'all' }));
        expect(blockOf(draft(), 'b1').show).toBeUndefined();
    });

    it('keepsATitleAndChangesTheTextsOfThePage', () => {
        store.dispatch(pageFieldTyped({ name: 'title', value: '' }));
        expect(draft().translations.de.title).toBe('Start');
        store.dispatch(pageFieldTyped({ name: 'description', value: 'Kurz' }));
        store.dispatch(translationChanged({ key: 'slug', value: '' }));
        expect(draft().translations.de).toMatchObject({ description: 'Kurz', slug: null });

        store.dispatch(viewAdded({ view: 'en', defaultLanguage: 'de' }));
        expect(draft().translations.en.title).toBe('Start');
        store.dispatch(viewRemoved({ view: 'de', site: SITE }));
        expect(editor().view).toBe('en');
    });

    it('takesATextInTheViewItWasTypedInAlsoWhenAnotherOneIsAboutToShow', () => {
        // the preview still shows German while English is loading
        store.dispatch(viewChosen('en'));
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Guten Tag', view: 'de' }));
        store.dispatch(pageFieldTyped({ name: 'title', value: 'Startseite', view: 'de' }));
        expect(blockOf(draft(), 'b1').data.heading).toEqual({ de: 'Guten Tag' });
        expect(draft().translations.de.title).toBe('Startseite');
    });

    it('addsAPostWrittenFromLatestPostsOnlyWhenChosenByHand', () => {
        store.dispatch(postCreatedFor({ blockId: 'b1', postId: 'p9' }));
        expect(blockOf(draft(), 'b1').data.posts).toBeUndefined();
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'selection', value: 'chosen' }));
        store.dispatch(postCreatedFor({ blockId: 'b1', postId: 'p9' }));
        expect(blockOf(draft(), 'b1').data.posts).toEqual(['p9']);
    });

    it('showsPanelsAndEarlierVersions', () => {
        store.dispatch(revisionShown({ id: 'r1' }));
        store.dispatch(panelOpened({ panel: 'versions' }));
        expect(editor()).toMatchObject({ panel: 'versions', viewing: null, revisions: null });
        store.dispatch(editorRefused(refusal('errors.map.addressMissing')));
        expect(editor().error.fallbackKey).toBe('errors.map.addressMissing');
        store.dispatch(panelClosed());
        expect(editor().panel).toBeNull();
    });
});

describe('EditorRequests', () => {
    it('opensThePageWithOneRequestAndFillsTheOtherSlicesOnTheWay', async () => {
        vi.clearAllMocks();
        await openThePage();
        // ticket #47: one request instead of some twenty
        expect(apiGet.mock.calls.map(([url]) => url)).toEqual(['/api/admin/editor/p1']);
        const state = store.getState();
        expect(state.site).toEqual({ site: SITE, homePageId: 'p1' });
        expect(state.events.scope).toEqual({});
        expect(state.editor.ai).toEqual({ enabled: false });
    });

    beforeEach(async () => {
        vi.clearAllMocks();
        await openThePage();
    });

    it('savesOnlyWhenChangedAndTakesTheNewVersion', async () => {
        await store.dispatch(saveDraft());
        expect(put).not.toHaveBeenCalled();

        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Neu' }));
        put.mockReturnValueOnce(answer({ ...page(), version: 2, unpublishedChanges: true }));
        await store.dispatch(saveDraft());
        expect(put.mock.calls[0][1]).toMatchObject({ version: 1, postDate: null });
        expect(editor()).toMatchObject({ status: 'saved', dirty: false, savedAt: 1 });
        // what the server answers about the page, not its texts: those typed meanwhile stay
        expect(draft()).toMatchObject({ version: 2, unpublishedChanges: true });
        expect(blockOf(draft(), 'b1').data.heading).toEqual({ de: 'Neu' });
    });

    it('sendsOneSaveAfterTheOtherWithTheNewestVersion', async () => {
        let first;
        put.mockReturnValueOnce(new Promise(resolve => { first = resolve; }));
        put.mockReturnValueOnce(answer({ ...page(), version: 3 }));
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Eins' }));
        const one = store.dispatch(saveDraft());
        // typed while the first save is on its way: the second waits for its answer
        await vi.waitFor(() => expect(put).toHaveBeenCalledTimes(1));
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Zwei' }));
        const two = store.dispatch(saveDraft());
        await Promise.resolve();
        expect(put).toHaveBeenCalledTimes(1);
        first({ data: { ...page(), version: 2 } });
        await Promise.all([one, two]);
        expect(put.mock.calls[1][1].version).toBe(2);
        expect(draft().version).toBe(3);
    });

    it('staysUnsavedWhenSavingFails', async () => {
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Neu' }));
        put.mockReturnValueOnce(Promise.reject(new Error('offline')));
        await store.dispatch(saveDraft());
        expect(editor()).toMatchObject({ status: 'error', dirty: true });
    });

    it('takesTheStateOfPublishingAndOfAnEarlierVersion', async () => {
        post.mockReturnValueOnce(answer({ ...page(), status: 'PUBLISHED', version: 5, unpublishedChanges: false }));
        await store.dispatch(publishDraft('p1'));
        expect(draft().version).toBe(5);
        post.mockReturnValueOnce(answer({ ...page(), id: 'p2', status: 'DRAFT' }));
        await store.dispatch(unpublishOne('p2'));
        expect(draft().status).toBe('PUBLISHED');
        post.mockReturnValueOnce(answer({ ...page(), version: 7 }));
        await store.dispatch(restoreVersion({ pageId: 'p1', revisionId: 'r1' }));
        expect(editor()).toMatchObject({ viewing: null, dirty: false });
        expect(draft().version).toBe(7);
        // changes discarded: the page as online, nothing left to save
        store.dispatch(blockValueChanged({ blockId: 'b1', path: 'heading', value: 'Getippt' }));
        post.mockReturnValueOnce(answer({ ...page(), version: 8 }));
        await store.dispatch(discardChanges('p1'));
        expect(post).toHaveBeenLastCalledWith('/api/admin/pages/p1/discard');
        expect(editor()).toMatchObject({ dirty: false, status: 'saved' });
        expect(blockOf(draft(), 'b1').data.heading).toEqual({ de: 'Hallo' });
    });

    it('editsTheEntryOfThisPageInAMenu', async () => {
        const items = [{ pageId: 'p2', labels: {}, level: 0 }, { pageId: 'p1', labels: { de: 'Start' }, level: 0 }];
        apiGet.mockImplementation((url) => answer(url.startsWith('/api/admin/menus/') ? items : []));
        await store.dispatch(openMenuEntry({ menu: 'MAIN' }));
        expect(editor().menuEdit).toEqual({ menu: 'MAIN', items, entryIndex: 1 });

        put.mockReturnValueOnce(answer(null));
        await store.dispatch(saveMenuItems({ menu: 'MAIN', items: [items[0]] }));
        // this page's entry removed: the panel has nothing to show
        expect(editor().menuEdit).toBeNull();

        await store.dispatch(moveMainMenuEntry({ from: 0, before: 0 }));
        expect(put).toHaveBeenCalledTimes(1);
    });
});

describe('MenuEdit', () => {
    const menu = () => [{ pageId: 'p2', labels: { de: 'Team' }, level: 0 }, { pageId: 'p1', labels: { de: 'Start' }, level: 0 },
        { pageId: 'p3', labels: { de: 'Kontakt' }, level: 0 }];

    beforeEach(async () => {
        vi.clearAllMocks();
        await openThePage();
        apiGet.mockImplementation((url) => answer(url.startsWith('/api/admin/menus/') ? menu() : []));
        await store.dispatch(openMenuEntry({ menu: 'MAIN' }));
    });

    const items = () => editor().menuEdit.items;

    it('changesLabelAndIconOfThisPagesEntry', () => {
        store.dispatch(menuEntryChanged({ kind: 'label', index: 1, view: 'de', text: 'Willkommen' }));
        store.dispatch(menuEntryChanged({ kind: 'icon', index: 1, name: 'home' }));
        expect(items()[1]).toMatchObject({ labels: { de: 'Willkommen' }, icon: 'home' });
    });

    it('followsThisPagesEntryWhenItMovesAndClosesWhenItIsGone', () => {
        store.dispatch(menuEntryChanged({ kind: 'move', index: 1, direction: -1 }));
        expect(items().map(item => item.pageId)).toEqual(['p1', 'p2', 'p3']);
        expect(editor().menuEdit.entryIndex).toBe(0);

        store.dispatch(menuEntryChanged({ kind: 'indent', index: 1 }));
        expect(items()[1].level).toBe(1);
        store.dispatch(menuEntryChanged({ kind: 'outdent', index: 1 }));
        expect(items()[1].level).toBe(0);

        store.dispatch(menuEntryChanged({ kind: 'add', entry: { pageId: 'p4', labels: { de: 'Neu' }, url: null }, parentIndex: 0 }));
        expect(items().find(item => item.pageId === 'p4').level).toBe(1);

        store.dispatch(menuEntryChanged({ kind: 'remove', index: 0 }));
        expect(editor().menuEdit.entryIndex).toBe(-1);
    });
});

describe('MissingViews', () => {
    it('offersTheViewsOfTheWebsiteThePageHasNotYet', () => {
        const site = { languages: ['de', 'en'], easyLanguages: ['de', 'en'] };
        const onlyGerman = { translations: { de: { title: 'Test' } } };
        // easy English only once English is there: its texts start from it
        expect(missingViews(onlyGerman, site)).toEqual(['de-x-easy', 'en']);
        expect(missingViews({ translations: { de: {}, en: {} } }, site)).toEqual(['de-x-easy', 'en-x-easy']);
    });
});
