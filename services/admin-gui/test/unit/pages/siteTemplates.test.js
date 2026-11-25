import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

/** A colour the palettes are made to fail with (Material 3 reaches the contrast with every real seed): the refusal is tested. */
const TOO_LIGHT = '#ffffff';
vi.mock('../../../../design-system/js/sitePalette.js', async (importOriginal) => {
    const real = await importOriginal();
    return { ...real, paletteFailures: (computed) => (computed.failing ? ['primary on surface: 1.2'] : real.paletteFailures(computed)),
        palettes: (seed, accent) => ({ ...real.palettes(seed, accent), ...(seed === TOO_LIGHT ? { failing: true } : {}) }) };
});

// the uploads (ZIP, WordPress export) go as FormData straight through axios
vi.mock('../../../src/libs/axios.min.js', () => ({ default: { post: vi.fn() } }));

import axios from '../../../src/libs/axios.min.js';
import { get as apiGet, post, put, remove } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { chosenFromAddress, currentTemplate, emptyBasics, nameHint, openTextKey, previewPath, saveForm, trimmedBasics }
    from '../../../src/domains/pages/entity/SiteTemplates.js';
import { basicsChanged, draftChanged, templateChosen } from '../../../src/domains/pages/entity/SiteTemplatesSlice.js';
import { widthChosen } from '../../../src/domains/pages/entity/TemplatePreviewSlice.js';
import { wordPressImportOpened } from '../../../src/domains/pages/entity/WordPressImportSlice.js';
import { applyChosenTemplate, launchWebsite, openLaunch, openSiteTemplates, openTemplatePreview, removeTemplate, runWordPressImport,
    saveWebsiteAsTemplate, takeOldColor, workOnTemplate } from '../../../src/domains/pages/control/SiteTemplateRequests.js';

const PRACTICE = { key: 'practice', own: false };
const OWN = { key: 'own-1', own: true, name: 'Meine Vorlage', description: 'Für Kunden' };
const TEMPLATES = [PRACTICE, OWN];

/** A colour of an old website taken over as it is. */
const READABLE = '#1d4ed8';

/** The texts: only the practice template has an example name. */
const translate = (key) => (key === 'siteTemplates.items.practice.example' ? 'Praxis Dr. Muster' : `[${key}]`);

const answer = (data) => Promise.resolve({ data });

describe('SiteTemplates', () => {
    it('takesATemplateFromTheAddressOnlyOnAnEmptyWebsite', () => {
        expect(chosenFromAddress(TEMPLATES, '?template=practice', true)).toBe('practice');
        expect(chosenFromAddress(TEMPLATES, '?template=practice', false)).toBeNull();
        expect(chosenFromAddress(TEMPLATES, '?template=gone', true)).toBeNull();
    });

    it('trimsTheBasicsAndHintsAnExampleName', () => {
        expect(trimmedBasics({ ...emptyBasics(), name: '  Praxis  ' }).name).toBe('Praxis');
        expect(nameHint('practice', translate)).toEqual({ key: 'siteTemplates.hints.nameExample', values: { example: 'Praxis Dr. Muster' } });
        expect(nameHint(OWN.key, translate)).toEqual({ key: 'siteTemplates.hints.name', values: {} });
    });

    it('startsTheFormFromTheOwnTemplateButKeepsWhatIsTyped', () => {
        expect(currentTemplate(TEMPLATES, OWN.key)).toBe(OWN);
        expect(currentTemplate(TEMPLATES, null)).toBeNull();
        expect(saveForm({ name: '', description: '' }, OWN)).toEqual({ name: OWN.name, description: OWN.description });
        expect(saveForm({ name: 'Neu', description: '' }, OWN)).toEqual({ name: 'Neu', description: '' });
        expect(saveForm({ name: '', description: '' }, null)).toEqual({ name: '', description: '' });
    });

    it('saysWhatIsKeptBeforeWorkingOnATemplate', () => {
        expect(openTextKey(true, OWN)).toBe('siteTemplates.collection.openEmpty');
        expect(openTextKey(false, OWN)).toBe('siteTemplates.collection.openKeepsCurrent');
        expect(openTextKey(false, null)).toBe('siteTemplates.collection.openKeepsNew');
    });

    it('opensOnlyPagesOfTheTemplateInThePreview', () => {
        const pages = [{ path: '/' }, { path: '/team' }];
        expect(previewPath('/team#top', pages)).toBe('/team');
        expect(previewPath('/elsewhere?x=1', pages)).toBeNull();
    });
});

describe('SiteTemplateRequests', () => {
    beforeEach(() => {
        vi.clearAllMocks();
    });

    it('loadsTheTemplatesAndAppliesTheChosenOneWithItsBasics', async () => {
        apiGet.mockImplementation((url) => {
            if (url === '/api/admin/site-templates/launch') {
                return answer({ pending: true, legal: [] });
            }
            return answer(url === '/api/admin/site-templates' ? { available: true, templates: TEMPLATES, current: null } : []);
        });
        await store.dispatch(openSiteTemplates());
        expect(store.getState().siteTemplates).toMatchObject({ loading: false, available: true, templates: TEMPLATES });

        store.dispatch(templateChosen('practice'));
        store.dispatch(basicsChanged({ name: 'name', value: ' Praxis ' }));
        post.mockReturnValueOnce(answer({ pages: 1 }));
        await store.dispatch(applyChosenTemplate());
        expect(post).toHaveBeenCalledWith('/api/admin/site-templates/practice/apply', { ...emptyBasics(), name: 'Praxis' });
        expect(store.getState().siteTemplates).toMatchObject({ applying: false, available: false, chosen: null });
        expect(store.getState().pageList.message).toEqual({ key: 'siteTemplates.done', values: {} });
    });

    it('keepsTheBasicsAndSaysWhyWhenApplyingFails', async () => {
        store.dispatch(templateChosen('practice'));
        post.mockReturnValueOnce(Promise.reject(new Error('invalid')));
        await store.dispatch(applyChosenTemplate());
        expect(store.getState().siteTemplates.chosen).toBe('practice');
        expect(store.getState().siteTemplates.applyError.fallbackKey).toBe('siteTemplates.invalid');
    });

    it('updatesTheOwnTemplateOrSavesANewOne', async () => {
        apiGet.mockReturnValue(answer({ available: false, templates: TEMPLATES, current: OWN.key }));
        await store.dispatch(openSiteTemplates());
        expect(store.getState().siteTemplates.form.name).toBe(OWN.name);

        store.dispatch(draftChanged({ name: 'description', value: ' Neu ' }));
        put.mockReturnValueOnce(answer(OWN));
        await store.dispatch(saveWebsiteAsTemplate({ asNew: false }));
        expect(put).toHaveBeenCalledWith(`/api/admin/site-templates/${OWN.key}`, { name: OWN.name, description: 'Neu' });
        expect(store.getState().siteTemplates.message).toEqual({ key: 'siteTemplates.collection.updated', values: { name: OWN.name } });

        post.mockReturnValueOnce(answer({ name: 'Kopie' }));
        await store.dispatch(saveWebsiteAsTemplate({ asNew: true }));
        expect(store.getState().siteTemplates.message.key).toBe('siteTemplates.collection.saved');
    });

    it('staysBusyWhileGoingToWorkOnATemplateAndDeletesOwnOnes', async () => {
        post.mockReturnValueOnce(answer({}));
        await store.dispatch(workOnTemplate({ key: OWN.key, backupName: 'Sicherung' }));
        expect(post).toHaveBeenCalledWith(`/api/admin/site-templates/${OWN.key}/edit`, { backupName: 'Sicherung' });
        expect(store.getState().siteTemplates.saving).toBe(true);

        remove.mockReturnValueOnce(answer(null));
        await store.dispatch(removeTemplate({ key: OWN.key, name: OWN.name }));
        expect(store.getState().siteTemplates).toMatchObject({ saving: false, message: { key: 'siteTemplates.collection.deleted' } });
    });

    it('showsOnlyThePageAskedForLastInThePreview', async () => {
        apiGet.mockImplementation((url) => {
            if (url.endsWith('/preview/pages')) {
                return answer([{ path: '/', title: 'Start' }]);
            }
            if (url.includes('/preview?path=')) {
                return answer(`<p>${decodeURIComponent(url.split('path=')[1])}</p>`);
            }
            return answer({ available: true, templates: TEMPLATES, current: null });
        });
        await store.dispatch(openTemplatePreview('practice'));
        await vi.waitFor(() => expect(store.getState().templatePreview.html).toBe('<p>/</p>'));
        expect(store.getState().templatePreview).toMatchObject({ loading: false, template: PRACTICE, available: true });

        store.dispatch(widthChosen('phone'));
        expect(store.getState().templatePreview.width).toBe('phone');
    });

    it('saysWhenTheTemplateOfThePreviewIsGone', async () => {
        apiGet.mockImplementation((url) => answer(url.endsWith('/preview/pages') ? [] : { available: false, templates: [], current: null }));
        await store.dispatch(openTemplatePreview('gone'));
        expect(store.getState().templatePreview.error.fallbackKey).toBe('siteTemplates.preview.notFound');
    });

    it('putsTheWebsiteOnlineAndSaysHowManyPages', async () => {
        apiGet.mockImplementation((url) => answer(url === '/api/admin/site-templates/launch' ? { pending: true, legal: [] } : []));
        await store.dispatch(openLaunch());
        expect(store.getState().siteLaunch.status.pending).toBe(true);

        const published = 3;
        post.mockReturnValueOnce(answer({ published }));
        await store.dispatch(launchWebsite());
        expect(store.getState().siteLaunch).toMatchObject({ busy: false, status: null });
        expect(store.getState().pageList.message).toEqual({ key: 'siteLaunch.launched', values: { count: published } });
    });

    it('importsWordPressAndTakesOnlyAReadableColour', async () => {
        store.dispatch(wordPressImportOpened());
        const report = { pages: 1, posts: 0, media: 0, skipped: 0, warnings: [], color: READABLE };
        axios.post.mockReturnValueOnce(answer(report));
        await store.dispatch(runWordPressImport(new File(['<rss/>'], 'export.xml')));
        expect(store.getState().wordPressImport).toMatchObject({ running: false, report });

        await store.dispatch(takeOldColor(TOO_LIGHT));
        expect(store.getState().wordPressImport.error.fallbackKey).toBe('errors.design.lowContrast');
        expect(put).not.toHaveBeenCalled();

        apiGet.mockReturnValueOnce(answer({ theme: 'klar' }));
        put.mockReturnValueOnce(answer({}));
        await store.dispatch(takeOldColor(READABLE));
        expect(store.getState().wordPressImport).toMatchObject({ colorTaken: true, takingColor: false, error: null });
        expect(put.mock.calls[0][1]).toMatchObject({ color: 'custom', customColor: READABLE, accentColor: null });
    });
});
