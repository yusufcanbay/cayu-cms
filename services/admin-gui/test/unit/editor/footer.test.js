import { describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: err?.code ?? null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, post, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { signedIn } from '../../../src/domains/auth/entity/SessionSlice.js';
import { blockOf } from '../../../src/domains/editor/entity/EditorDraft.js';
import editorReducer, { blockInserted, blockMoved, blockRemoved, blockValueChanged, footerLegalChosen, footerSocialAdded, footerSocialAddressTyped,
    footerSocialMoved, footerSocialPlatformChosen, footerSocialRemoved, footerToneChosen, initialState } from '../../../src/domains/editor/entity/EditorSlice.js';
import { openEditor } from '../../../src/domains/editor/control/EditorRequests.js';
import { footerPublished, saveFooterDraft } from '../../../src/domains/editor/control/FooterRequests.js';
import { AUTO_COLUMNS, FOOTER_ID_PREFIX, LIGHT_TONE, besideNeighbour, columnsOf, footerBlockId, footerForSaving, footerOf, holderOf, inFooter, schemasOf, toneOf } from '../../../src/domains/editor/entity/FooterEdit.js';

const TEXT = { type: 'text', fields: { text: { kind: 'text', translatable: true } } };
const FOOTER_TEXT = { type: 'footer-text', place: 'footer', fields: { text: { kind: 'text', translatable: true } } };
const FOOTER_SOCIAL = { type: 'footer-social', place: 'footer', options: { span: { kind: 'choice', choices: ['column', 'row'], default: 'column' } } };
const FOOTER_BUTTON = { type: 'footer-button', place: 'footer', fields: { label: { kind: 'text', translatable: true }, link: { kind: 'url' } } };

const page = () => ({ id: 'p1', status: 'PUBLISHED', unpublishedChanges: false, version: 1, postDate: null, views: { de: { published: true, missing: [] } },
    translations: { de: { slug: 'start', title: 'Start', description: null } }, content: { blocks: [{ id: 'b1', type: 'text', data: {} }] } });
const savedFooter = () => ({ footer: { blocks: [{ id: 'footer-text', type: 'footer-text', data: { text: { de: 'Hallo' } } }], legal: { imprint: 'i1', privacy: null } },
    changed: false });

const answer = (data) => Promise.resolve({ data });
const editor = () => store.getState().editor;

/** The editor opened on the page by someone of the given role. */
async function openAs(role) {
    store.dispatch(signedIn({ name: 'Test', role }));
    apiGet.mockImplementation((url) => {
        // as the server answers (EditorAdminResource): the footer and its components only for an admin
        const admin = role === 'ADMIN';
        const opened = { page: page(), site: { defaultLanguage: 'de', languages: ['de'], easyLanguages: [] }, homePage: { pageId: null }, pages: [],
            components: [TEXT], footerComponents: admin ? [FOOTER_TEXT, FOOTER_BUTTON, FOOTER_SOCIAL] : [], icons: {}, forms: [], media: [], addresses: [],
            extensionBlocks: [], footer: admin ? savedFooter() : null, events: [], eventCategories: [], eventScope: {}, ai: { enabled: false }, review: null };
        return answer(url === '/api/admin/editor/p1' ? opened : []);
    });
    await store.dispatch(openEditor({ pageId: 'p1', askedView: null }));
}

describe('FooterEdit', () => {
    it('holdsTheFooterLikeAPageAndSendsOnlyBlocksAndLegal', () => {
        const footer = footerOf({ footer: { blocks: [] }, changed: true });
        expect(footer).toEqual({ content: { blocks: [] }, legal: { imprint: null, privacy: null }, columns: AUTO_COLUMNS, tone: LIGHT_TONE, social: [], changed: true });
        expect(footerForSaving(footer)).toEqual({ blocks: [], legal: { imprint: null, privacy: null }, social: [] });
    });

    it('choosesColumnsFromAsManyAsFitUpToFour', () => {
        // stored as a number, as many as fit by none
        expect(columnsOf(undefined)).toBe(AUTO_COLUMNS);
        expect(columnsOf(1)).toBe('1');
        expect(columnsOf(4)).toBe('4');
        // beyond the choices: as many as fit
        expect(columnsOf(5)).toBe(AUTO_COLUMNS);
        expect(columnsOf(0)).toBe(AUTO_COLUMNS);
        const footer = footerOf({ footer: { blocks: [], columns: 3 }, changed: false });
        expect(footerForSaving(footer).columns).toBe(3);
        expect(footerForSaving({ ...footer, columns: AUTO_COLUMNS })).not.toHaveProperty('columns');
    });

    it('choosesLightDarkOrBlackAndSendsAllButLight', () => {
        // light by none, as every footer before it could be chosen; an unknown tone is light too
        expect(toneOf(undefined)).toBe(LIGHT_TONE);
        expect(toneOf('dark')).toBe('dark');
        expect(toneOf('black')).toBe('black');
        expect(toneOf('grey')).toBe(LIGHT_TONE);
        const footer = footerOf({ footer: { blocks: [], tone: 'dark' }, changed: false });
        expect(footerForSaving(footer).tone).toBe('dark');
        expect(footerForSaving({ ...footer, tone: LIGHT_TONE })).not.toHaveProperty('tone');
    });

    it('givesANewBlockAnIdNoneOfTheFooterHas', () => {
        expect(footerBlockId([])).toBe(`${FOOTER_ID_PREFIX}1`);
        // footer-2 is taken: the next free one
        expect(footerBlockId([{ id: 'footer-text' }, { id: 'footer-2' }])).toBe('footer-3');
    });

    it('findsWhatAChangeIsAbout', () => {
        const thePage = { content: { blocks: [{ id: 'b1' }] } };
        const footer = { content: { blocks: [{ id: 'footer-1' }] } };
        expect(holderOf(thePage, footer, { blockId: 'footer-1' })).toBe(footer);
        expect(holderOf(thePage, footer, { footer: true })).toBe(footer);
        expect(holderOf(thePage, footer, { blockId: 'b1' })).toBe(thePage);
        // an editor has no footer: everything is about the page
        expect(holderOf(thePage, null, { footer: true })).toBe(thePage);
        expect(inFooter(null, 'footer-1')).toBe(false);
    });

    it('splitsTheComponentsByPlace', () => {
        expect(schemasOf([TEXT, FOOTER_TEXT], 'page')).toEqual([TEXT]);
        expect(schemasOf([TEXT, FOOTER_TEXT], 'footer')).toEqual([FOOTER_TEXT]);
    });
});

describe('FooterEdit: the profiles of the social media links (a draft of the footer)', () => {
    const INSTAGRAM = 'https://www.instagram.com/praxis';

    it('holdsTheProfilesAsRowsAndSendsThoseWithAnAddress', () => {
        const footer = footerOf({ footer: { blocks: [], social: [{ platform: 'xing', url: 'https://www.xing.com/profile/a' }] }, changed: false });
        expect(footer.social).toEqual([{ platform: 'xing', url: 'https://www.xing.com/profile/a', chosen: true }]);
        expect(footerForSaving({ ...footer, social: [...footer.social, { platform: 'other', url: ' ', chosen: false }] }).social)
            .toEqual([{ platform: 'xing', url: 'https://www.xing.com/profile/a' }]);
    });

    it('addsTypesChoosesMovesAndRemovesAProfileAsAChangeOfTheFooter', () => {
        const footer = footerOf({ footer: { blocks: [], social: [{ platform: 'xing', url: 'https://www.xing.com/profile/a' }] }, changed: false });
        let state = { ...initialState, page: { content: { blocks: [] } }, footer };
        state = editorReducer(state, footerSocialAdded({ footer: true }));
        state = editorReducer(state, footerSocialAddressTyped({ index: 1, url: INSTAGRAM, footer: true }));
        // the platform follows the address until one is chosen by hand
        expect(state.footer.social[1]).toEqual({ platform: 'instagram', url: INSTAGRAM, chosen: false });
        expect(state.footerDirty).toBe(true);
        expect(state.dirty).toBe(false);
        state = editorReducer(state, footerSocialPlatformChosen({ index: 1, platform: 'other', footer: true }));
        expect(state.footer.social[1].chosen).toBe(true);
        state = editorReducer(state, footerSocialMoved({ index: 1, to: 0, footer: true }));
        expect(state.footer.social.map(row => row.url)).toEqual([INSTAGRAM, 'https://www.xing.com/profile/a']);
        state = editorReducer(state, footerSocialRemoved({ index: 0, footer: true }));
        expect(state.footer.social.map(row => row.url)).toEqual(['https://www.xing.com/profile/a']);
    });
});

describe('FooterEdit: the social media block and the moves', () => {
    it('savesTheSocialMediaBlockWithoutProfilesOfItsOwn', () => {
        // an older draft kept profiles in the block: they are in the settings now
        const footer = { content: { blocks: [{ id: 's', type: 'footer-social', data: { links: [{ url: 'https://x.example/' }] } }, { id: 't', type: 'footer-text', data: { text: { de: 'a' } } }] },
            legal: {} };
        expect(footerForSaving(footer).blocks).toEqual([{ id: 's', type: 'footer-social', data: {} }, { id: 't', type: 'footer-text', data: { text: { de: 'a' } } }]);
    });

    it('movesSidewaysOnlyBesideANeighbourInTheSameRow', () => {
        // two columns side by side, then a full-width row below them
        const tops = [0, 0.5, 80];
        expect(besideNeighbour(tops, 0)).toBe(true);
        expect(besideNeighbour(tops, 1)).toBe(true);
        expect(besideNeighbour(tops, 2)).toBe(false);
        // one pixel apart is another row already
        expect(besideNeighbour([0, 1], 0)).toBe(false);
        expect(besideNeighbour([0], 0)).toBe(false);
    });
});

describe('the footer in the editor (ticket #45)', () => {
    it('isNotLoadedForAnEditor', async () => {
        await openAs('EDITOR');
        expect(editor().footer).toBeNull();
        expect(editor().schemas['footer-text']).toBeUndefined();
    });

    it('isLoadedForAnAdminWithItsComponents', async () => {
        await openAs('ADMIN');
        expect(editor().footer.content.blocks.map(block => block.id)).toEqual(['footer-text']);
        expect(editor().footer.legal).toEqual({ imprint: 'i1', privacy: null });
        expect(editor().schemas['footer-button']).toEqual(FOOTER_BUTTON);
    });

    it('changesTheFooterNotThePage', async () => {
        await openAs('ADMIN');
        store.dispatch(blockValueChanged({ blockId: 'footer-text', path: 'text', value: 'Neu' }));
        expect(editor().footer.content.blocks[0].data.text.de).toBe('Neu');
        expect(editor()).toMatchObject({ footerDirty: true, dirty: false, status: 'unsaved' });
        expect(blockOf(editor().page, 'footer-text', editor().footer).data.text.de).toBe('Neu');
    });

    it('addsMovesAndRemovesBlocksOfTheFooter', async () => {
        await openAs('ADMIN');
        store.dispatch(blockInserted({ position: 0, type: 'footer-button', footer: true }));
        expect(editor().insertedId).toBe('footer-2');
        expect(editor().footer.content.blocks.map(block => block.id)).toEqual(['footer-2', 'footer-text']);
        expect(editor().page.content.blocks).toHaveLength(1);
        store.dispatch(blockMoved({ blockId: 'footer-2', delta: 1 }));
        expect(editor().footer.content.blocks.map(block => block.id)).toEqual(['footer-text', 'footer-2']);
        store.dispatch(blockRemoved({ blockId: 'footer-text' }));
        expect(editor().footer.content.blocks.map(block => block.id)).toEqual(['footer-2']);
        expect(editor().dirty).toBe(false);
    });

    it('savesTheLegalPagesChosenWithTheBlocks', async () => {
        await openAs('ADMIN');
        store.dispatch(footerLegalChosen({ kind: 'privacy', pageId: 'p9', footer: true }));
        put.mockReturnValue(answer({ ...savedFooter(), changed: true }));
        await store.dispatch(saveFooterDraft());
        expect(put).toHaveBeenCalledWith('/api/admin/footer', { blocks: savedFooter().footer.blocks, legal: { imprint: 'i1', privacy: 'p9' }, social: [] });
        expect(editor()).toMatchObject({ footerDirty: false, status: 'saved' });
        expect(editor().footer.changed).toBe(true);
    });

    it('savesTheDarkToneChosenWithTheBlocks', async () => {
        await openAs('ADMIN');
        store.dispatch(footerToneChosen({ tone: 'dark', footer: true }));
        put.mockReturnValue(answer({ ...savedFooter(), changed: true }));
        await store.dispatch(saveFooterDraft());
        expect(put).toHaveBeenCalledWith('/api/admin/footer', { blocks: savedFooter().footer.blocks, legal: savedFooter().footer.legal, tone: 'dark', social: [] });
        expect(editor().footer.tone).toBe('dark');
    });

    it('doesNotSaveAnUnchangedFooter', async () => {
        await openAs('ADMIN');
        put.mockClear();
        await store.dispatch(saveFooterDraft());
        expect(put).not.toHaveBeenCalled();
    });

    it('keepsTheChangeUnsavedWhenTheServerRefuses', async () => {
        await openAs('ADMIN');
        store.dispatch(footerLegalChosen({ kind: 'imprint', pageId: '', footer: true }));
        expect(editor().footer.legal.imprint).toBeNull();
        put.mockReturnValue(Promise.reject({ code: 'footer.invalid' }));
        await store.dispatch(saveFooterDraft());
        expect(editor()).toMatchObject({ footerDirty: true, status: 'error' });
    });

    it('isNoLongerChangedOncePublished', async () => {
        await openAs('ADMIN');
        put.mockReturnValue(answer({ ...savedFooter(), changed: true }));
        store.dispatch(footerLegalChosen({ kind: 'privacy', pageId: 'p9', footer: true }));
        await store.dispatch(saveFooterDraft());
        post.mockReturnValue(answer(savedFooter()));
        await store.dispatch(footerPublished());
        expect(post).toHaveBeenCalledWith('/api/admin/footer/publish');
        expect(editor().footer.changed).toBe(false);
    });

    it('leavesTheBuildToThePagePublishedWithIt', async () => {
        await openAs('ADMIN');
        post.mockReturnValue(answer(savedFooter()));
        await store.dispatch(footerPublished({ build: false }));
        // the page published right after builds the website once, with the new footer
        expect(post).toHaveBeenLastCalledWith('/api/admin/footer/publish?build=false');
        expect(editor().footer.changed).toBe(false);
    });

    it('saysWhyPublishingWasRefused', async () => {
        await openAs('ADMIN');
        post.mockReturnValue(Promise.reject({ code: 'footer.legalMissing' }));
        await store.dispatch(footerPublished());
        expect(editor().error.code).toBe('footer.legalMissing');
    });
});
