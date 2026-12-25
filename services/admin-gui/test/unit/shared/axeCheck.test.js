// @vitest-environment happy-dom
import { afterEach, expect, it, vi } from 'vitest';
import { checkPreview } from '../../../src/shared/services/AxeCheck.js';

afterEach(() => {
    vi.unstubAllGlobals();
    document.documentElement.lang = '';
});

/** A page of the preview with one finding of axe. */
const page = () => ({ defaultView: { axe: { run: async () => ({ violations: [{ id: 'color-contrast', help: 'English text' }] }) } }, getAnimations: () => [] });

it('checksWithTheEnglishTextsWhenTheGermanOnesCannotBeLoadedAndAsksForThemAgain', async () => {
    document.documentElement.lang = 'de';
    vi.stubGlobal('fetch', vi.fn().mockRejectedValueOnce(new Error('offline'))
        .mockResolvedValue({ ok: true, json: async () => ({ rules: { 'color-contrast': { help: 'Deutscher Text' } } }) }));
    expect((await checkPreview(page()))[0].help).toBe('English text');
    expect((await checkPreview(page()))[0].help).toBe('Deutscher Text');
});
