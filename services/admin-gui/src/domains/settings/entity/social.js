import SOCIAL from '../../../../../contracts/social.json' with { type: 'json' };

/*
 * The social media links of the website (ticket #28), pure: the platforms of contracts/social.json (shared with core, SocialPlatforms) and the platform
 * a profile address tells.
 */

/** The platforms in the order they are offered, "other" last. */
export const SOCIAL_PLATFORMS = Object.keys(SOCIAL.platforms);
export const OTHER = 'other';
const MASTODON = 'mastodon';
/** Mastodon runs on many servers: an address on an unknown host whose path starts with this is taken for it. */
const MASTODON_PATH = '/@';
/** The front of a host that is still the same site ("www.instagram.com" is instagram.com). */
const WWW = 'www.';

/** The name of a platform (a brand, the same in every language); "other" by the admin's text. */
export function platformName(key, get) {
    const name = SOCIAL.platforms[key]?.name;
    return name || get('settings.social.other');
}

/** The platform of a profile address: by its host, an unknown host with a path /@… Mastodon, else "other" — as core does it. */
export function platformOf(url) {
    let address;
    try {
        address = new URL(url.trim());
    } catch {
        // not (yet) an address: no platform told
        return OTHER;
    }
    let host = address.hostname.toLowerCase();
    if (host.startsWith(WWW)) {
        host = host.slice(WWW.length);
    }
    const found = SOCIAL_PLATFORMS.find(key => SOCIAL.platforms[key].hosts.some(known => host === known || host.endsWith(`.${known}`)));
    if (found) {
        return found;
    }
    return address.pathname.startsWith(MASTODON_PATH) ? MASTODON : OTHER;
}

/** A row of the draft from a saved link: its platform counts as chosen (a new address does not change it). */
export const socialRow = (link) => ({ platform: link.platform, url: link.url, chosen: true });

/** The row with a new address: the platform it tells, unless one was chosen by hand. */
export function addressTyped(row, url) {
    if (row.chosen) {
        return { ...row, url };
    }
    return { ...row, url, platform: platformOf(url) };
}

/** What the server takes: the rows with an address, without what only the draft knows. */
export const socialBody = (rows) => rows.filter(row => row.url.trim() !== '').map(row => ({ platform: row.platform, url: row.url.trim() }));

/** The rows with the one at {@code index} moved to {@code to} — unchanged when {@code to} is outside. */
export function movedRow(rows, index, to) {
    if (to < 0 || to >= rows.length) {
        return rows;
    }
    const moved = [...rows];
    const [row] = moved.splice(index, 1);
    moved.splice(to, 0, row);
    return moved;
}
