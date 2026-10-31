import { describe, expect, it } from 'vitest';
import { HIGH_MINIMUM, PAIRS, SURFACE_ROLES, contrast, paletteFailures, palettes } from '../../../design-system/js/sitePalette.js';

describe('sitePalette', () => {
    it('computesEveryVariantAlsoInHighContrastAndForEveryBackground', () => {
        const keys = Object.keys(palettes('#ddad22'));
        expect(keys.filter(key => !key.includes('-')).sort()).toEqual(['brand', 'brandHigh', 'calm', 'calmHigh', 'vivid', 'vividHigh']);
        expect(keys).toContain('calm-white');
        expect(keys).toContain('brandHigh-colored');
    });

    it('whiteBackgroundHasNoColourAndColoredMore', () => {
        const computed = palettes('#4caf50');
        expect(Object.keys(computed['calm-white'])).toEqual(SURFACE_ROLES);
        expect(computed['calm-white'].surface).toBe('#ffffff');
        // grey: red, green and blue the same
        const [red, green, blue] = [1, 3, 5].map(offset => computed['calm-white'].surfaceContainer.slice(offset, offset + 2));
        expect(new Set([red, green, blue]).size).toBe(1);
        expect(computed['calm-colored'].surface).not.toBe(computed.calm.surface);
    });

    it('accentColourGivesTheAccentTiles', () => {
        const withAccent = palettes('#2196f3', '#ff9800');
        const without = palettes('#2196f3');
        expect(withAccent.calm.tertiaryContainer).not.toBe(without.calm.tertiaryContainer);
        expect(withAccent.calm.primary).toBe(without.calm.primary);
        // "brand" shows the accent colour itself
        expect(withAccent.brand.tertiaryContainer).toBe('#ff9800');
        expect(paletteFailures(withAccent)).toEqual([]);
    });

    it('highContrastReachesSevenToOneForEveryPair', () => {
        // a few seeds that are hard for contrast: light yellow, bright cyan, grey, deep blue
        for (const seed of ['#ffeb3b', '#00bcd4', '#9e9e9e', '#1a237e', '#ddad22']) {
            const computed = palettes(seed);
            expect(paletteFailures(computed), seed).toEqual([]);
            for (const [fg, bg] of PAIRS) {
                expect(contrast(computed.calmHigh[fg], computed.calmHigh[bg])).toBeGreaterThanOrEqual(HIGH_MINIMUM);
            }
        }
    });

    it('checksHighContrastPalettesStrictly', () => {
        // the standard palette in the place of the high one: below 7:1 somewhere
        const computed = palettes('#ddad22');
        expect(paletteFailures({ ...computed, calmHigh: computed.calm }).length).toBeGreaterThan(0);
    });
});
