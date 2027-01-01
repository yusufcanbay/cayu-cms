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

import { get as apiGet, put } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { SITE_COLORS } from '../../../../design-system/js/sitePalette.js';
import { LOW_CONTRAST, ownAccent, previewChoice, withColors } from '../../../src/domains/design/entity/DesignDraft.js';
import reducer, { accentChosen, customColorChosen, designChanged, isDirty, previewFailed, previewMoved } from '../../../src/domains/design/entity/DesignSlice.js';
import { openDesign, saveDesignDraft } from '../../../src/domains/design/control/DesignRequests.js';

const PRESET = SITE_COLORS[0];
/** A dark own colour that passes. */
const DARK_OWN = '#1b4d3e';

const DESIGN = { color: PRESET.key, accentColor: null, scheme: 'tonal', theme: 'klar' };
const SITE = { defaultLanguage: 'de', languages: ['de', 'en'] };
const HOME = { id: 'p1', translations: { de: { slug: '' } } };
const ENGLISH_ONLY = { id: 'p2', translations: { en: { slug: 'about' } } };

describe('DesignDraft', () => {
    it('needsNoPalettesForAPresetColourWithoutAccent', () => {
        expect(withColors(DESIGN, { theme: 'sanft' })).toEqual({ design: { ...DESIGN, theme: 'sanft' }, computed: false, rejected: false });
    });

    it('computesThePalettesOfAnOwnColourOrRefusesATooWeakOne', () => {
        const own = withColors(DESIGN, { color: 'custom', customColor: DARK_OWN });
        expect(own).toMatchObject({ computed: true, rejected: false, design: { color: 'custom', customColor: DARK_OWN } });
        expect(own.design.customPalettes).toBeTruthy();
        const weak = withColors(DESIGN, { color: 'custom', customColor: TOO_LIGHT });
        expect(weak).toEqual({ design: DESIGN, computed: true, rejected: true });
    });

    it('knowsAnOwnAccentAndWhatThePreviewShowsFirst', () => {
        expect(ownAccent({ accentColor: PRESET.seed })).toBe(false);
        expect(ownAccent({ accentColor: DARK_OWN })).toBe(true);
        expect(previewChoice([ENGLISH_ONLY, HOME], 'p1', SITE)).toEqual({ pageId: 'p1', view: 'de' });
        expect(previewChoice([ENGLISH_ONLY], null, SITE)).toEqual({ pageId: 'p2', view: 'en' });
        expect(previewChoice([], null, SITE)).toEqual({ pageId: null, view: null });
    });
});

describe('DesignSlice', () => {
    const opened = reducer(undefined, openDesign.fulfilled({ design: DESIGN, colors: [], themes: [], site: SITE, homeId: 'p1', pages: [HOME] }, 'o1'));

    it('takesAChoiceAndKeepsTheDesignWhenTheContrastIsTooWeak', () => {
        let state = reducer(opened, designChanged({ key: 'corners', value: 'round' }));
        expect(state.draft.corners).toBe('round');
        state = reducer(state, customColorChosen(TOO_LIGHT));
        expect(state).toMatchObject({ error: LOW_CONTRAST, draft: { color: PRESET.key } });
        state = reducer(state, customColorChosen(DARK_OWN));
        expect(state).toMatchObject({ error: null, draft: { color: 'custom' } });
        state = reducer(state, accentChosen(null));
        expect(state.draft.accentColor).toBeNull();
    });

    it('knowsWhetherAChoiceIsNotAppliedYet', () => {
        expect(isDirty(opened)).toBe(false);
        const chosen = reducer(opened, designChanged({ key: 'theme', value: 'solide' }));
        expect(isDirty(chosen)).toBe(true);
        expect(isDirty(reducer(chosen, designChanged({ key: 'theme', value: 'klar' })))).toBe(false);
        expect(isDirty(reducer(chosen, saveDesignDraft.fulfilled(chosen.draft, 's1')))).toBe(false);
        // an accent and back to automatic: as before, though the computed palettes stay stored
        const accent = reducer(opened, accentChosen(DARK_OWN));
        expect(isDirty(accent)).toBe(true);
        expect(isDirty(reducer(accent, accentChosen(null)))).toBe(false);
    });

    it('triesThePreviewAgainWithTheNextChoice', () => {
        const failed = reducer(opened, previewFailed({ fallbackKey: 'design.previewFailed' }));
        expect(reducer(failed, designChanged({ key: 'theme', value: 'solide' })).previewError).toBeNull();
        expect(reducer(failed, customColorChosen(DARK_OWN)).previewError).toBeNull();
    });

    it('movesThePreviewAndMarksWhenItWasSaved', () => {
        let state = reducer(opened, previewMoved({ pageId: 'p2', view: 'en' }));
        expect(state.preview).toEqual({ pageId: 'p2', view: 'en' });
        state = reducer(state, saveDesignDraft.fulfilled(DESIGN, 's1'));
        expect(state).toMatchObject({ saving: false, message: 'design.saved', savedAt: 's1' });
    });
});

describe('DesignRequests', () => {
    beforeEach(() => {
        apiGet.mockReset();
        put.mockReset();
    });

    it('opensWithTheStartPageInThePreviewAndSavesTheDraft', async () => {
        apiGet.mockImplementation(async (url) => {
            const answers = { '/api/admin/settings/design': DESIGN, '/api/admin/settings/design/colors': [PRESET.key],
                '/api/admin/settings/design/themes': ['klar'], '/api/admin/settings/site': SITE, '/api/admin/settings/home-page': { pageId: 'p1' },
                '/api/admin/pages': [HOME] };
            return { data: answers[url] };
        });
        put.mockImplementation(async (url, body) => ({ data: body }));
        await store.dispatch(openDesign());
        expect(store.getState().design).toMatchObject({ loading: false, preview: { pageId: 'p1', view: 'de' } });
        store.dispatch(designChanged({ key: 'font', value: 'serif' }));
        await store.dispatch(saveDesignDraft());
        expect(put).toHaveBeenCalledWith('/api/admin/settings/design', expect.objectContaining({ font: 'serif' }));
    });
});
