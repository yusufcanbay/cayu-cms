import { describe, expect, it } from 'vitest';
import { HIGH_MINIMUM, PAIRS, contrast, paletteFailures, palettes } from '../../../design-system/js/sitePalette.js';

describe('sitePalette', () => {
    it('computesEveryVariantAlsoInHighContrast', () => {
        expect(Object.keys(palettes('#ddad22')).sort()).toEqual(['brand', 'brandHigh', 'calm', 'calmHigh', 'vivid', 'vividHigh']);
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
