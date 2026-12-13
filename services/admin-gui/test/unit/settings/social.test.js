import { beforeEach, describe, expect, it, vi } from 'vitest';

vi.mock('../../../src/shared/services/Action.js', () => ({ get: vi.fn(), put: vi.fn(), post: vi.fn(), remove: vi.fn(),
    errorInfo: (err, fallbackKey = 'errors.generic') => ({ code: null, details: {}, cancelled: false, fallbackKey }) }));

import { get as apiGet, put as apiPut } from '../../../src/shared/services/Action.js';
import store from '../../../src/store/Store.js';
import { OTHER, SOCIAL_PLATFORMS, addressTyped, platformName, platformOf, socialBody } from '../../../src/domains/settings/entity/social.js';
import { socialAddressTyped, socialPlatformChosen, socialRowAdded, socialRowRemoved } from '../../../src/domains/settings/entity/SocialSlice.js';
import { openSocial, saveSocial } from '../../../src/domains/settings/control/SocialRequests.js';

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

describe('the card of the links', () => {
    beforeEach(() => vi.clearAllMocks());

    it('loads, adds a row, takes the platform from the address, saves what the server answers', async () => {
        apiGet.mockResolvedValue({ data: [{ platform: 'facebook', url: 'https://facebook.com/praxis' }] });
        await store.dispatch(openSocial());
        store.dispatch(socialRowAdded());
        store.dispatch(socialAddressTyped({ index: 1, url: INSTAGRAM }));
        expect(store.getState().social.rows[1]).toEqual({ platform: 'instagram', url: INSTAGRAM, chosen: false });
        store.dispatch(socialPlatformChosen({ index: 1, platform: OTHER }));
        store.dispatch(socialAddressTyped({ index: 1, url: 'https://x.com/praxis' }));
        expect(store.getState().social.rows[1].platform).toBe(OTHER);

        store.dispatch(socialRowRemoved(0));
        apiPut.mockResolvedValue({ data: [{ platform: OTHER, url: 'https://x.com/praxis' }] });
        await store.dispatch(saveSocial());
        expect(apiPut).toHaveBeenCalledWith('/api/admin/social', [{ platform: OTHER, url: 'https://x.com/praxis' }]);
        expect(store.getState().social.message).toBe('settings.social.saved');
    });
});
