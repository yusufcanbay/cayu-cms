import { describe, expect, it } from 'vitest';
import { slugify, SLUG_PATTERN } from '../../src/shared/utils/slug.js';

describe('slugify', () => {
    it('turnsGermanTitlesIntoAddresses', () => {
        expect(slugify('Über uns & Team')).toBe('ueber-uns-team');
        expect(slugify('Straße, Größe, Café')).toBe('strasse-groesse-cafe');
        expect(slugify('  --Leistungen 2026!--  ')).toBe('leistungen-2026');
    });

    it('alwaysMatchesTheBackendRule', () => {
        for (const title of ['Ärzte', 'A  B', 'x'.repeat(300) + ' y', '!!!a!!!']) {
            expect(slugify(title)).toMatch(SLUG_PATTERN);
        }
    });

    it('returnsEmptyForTitlesWithoutLettersOrDigits', () => {
        expect(slugify('!!!')).toBe('');
        expect(slugify(undefined)).toBe('');
    });
});
