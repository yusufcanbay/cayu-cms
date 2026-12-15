import { describe, expect, it } from 'vitest';

import { OTHER, SOCIAL_PLATFORMS, addressTyped, movedRow, platformName, platformOf, socialBody } from '../../../src/domains/settings/entity/social.js';

const INSTAGRAM = 'https://www.instagram.com/praxis';
const get = (key) => key;

describe('platformOf', () => {
    it('knows a platform by its host, also below it and with www', () => {
        expect(platformOf(INSTAGRAM)).toBe('instagram');
        expect(platformOf('https://de.linkedin.com/company/praxis')).toBe('linkedin');
        expect(platformOf('https://youtu.be/abc')).toBe('youtube');
        expect(platformOf('  https://twitter.com/praxis ')).toBe('x');
    });

    it('takes no host that only ends with the same letters', () => {
        // "notinstagram.com" is not instagram.com: only the host itself or one below it with a dot
        expect(platformOf('https://notinstagram.com/praxis')).toBe(OTHER);
    });

    it('takes an unknown host with /@ for Mastodon, other paths for other', () => {
        expect(platformOf('https://social.example/@praxis')).toBe('mastodon');
        expect(platformOf('https://example.org/praxis')).toBe(OTHER);
        expect(platformOf('instagram.com/praxis')).toBe(OTHER);
    });
});

describe('the draft of the links', () => {
    it('a new address chooses the platform until one is chosen by hand', () => {
        const typed = addressTyped({ platform: OTHER, url: '', chosen: false }, INSTAGRAM);
        expect(typed.platform).toBe('instagram');
        const chosen = addressTyped({ platform: 'facebook', url: '', chosen: true }, INSTAGRAM);
        expect(chosen.platform).toBe('facebook');
    });

    it('sends only rows with an address, stripped, without what only the draft knows', () => {
        expect(socialBody([{ platform: 'x', url: ' https://x.com/a ', chosen: true }, { platform: OTHER, url: '  ', chosen: false }]))
            .toEqual([{ platform: 'x', url: 'https://x.com/a' }]);
    });

    it('names the platforms by their brand, "other" by the admin text, "other" last', () => {
        expect(platformName('youtube', get)).toBe('YouTube');
        expect(platformName(OTHER, get)).toBe('settings.social.other');
        expect(SOCIAL_PLATFORMS.at(-1)).toBe(OTHER);
    });
});

describe('movedRow (the order of the profiles in the footer, ticket #45)', () => {
    const rows = ['a', 'b', 'c'];

    it('moves a row one up or down', () => {
        expect(movedRow(rows, 1, 0)).toEqual(['b', 'a', 'c']);
        expect(movedRow(rows, 1, 2)).toEqual(['a', 'c', 'b']);
    });

    it('leaves the rows as they are beyond the first and the last', () => {
        expect(movedRow(rows, 0, -1)).toBe(rows);
        expect(movedRow(rows, 2, rows.length)).toBe(rows);
    });
});
