/*
 * What a website holds, to see whether an update lost anything: every text and id the admin gives for its content, and every address of the
 * website's sitemap. Called by scripts/update-from-release-test.sh, before the update by the old version and after it by the new one:
 *   CAYU_URL=… CAYU_TOKEN=… node inventory.mjs save file.json
 *   CAYU_URL=… CAYU_TOKEN=… node inventory.mjs compare file.json     lists what is missing, exit code 1
 * It compares values, not fields: a new version may rename a field or add some, but no text of a person may be gone.
 */
import { readFile, writeFile } from 'node:fs/promises';

const { CAYU_URL: BASE, CAYU_TOKEN: TOKEN } = process.env;

/**
 * Lists of the admin; those with an address for one entry (detail) are read entry by entry, only there is the whole content — or a part of it has an
 * address below the entry (below). insteadOf: newer versions have it there, those before at the old address.
 */
const CONTENT = [
    { path: 'pages', detail: true },
    { path: 'media' },
    { path: 'events' },
    { path: 'event-categories' },
    { path: 'forms', below: '/delivery' },
    { path: 'addresses' },
    { path: 'menus/MAIN' },
    { path: 'menus/FOOTER' },
    { path: 'footer' },
    // since the version after 0.3.0 the social media links come with the footer
    { path: 'footer/stored', insteadOf: 'social' },
    { path: 'settings/country' },
    { path: 'settings/site' },
    { path: 'settings/design' },
    { path: 'settings/home-page' },
];

/** Fields that say when something was saved — an update that converts content may set them anew. */
const SAVED_AT = new Set(['dateCreated', 'dateUpdated', 'createdAt', 'updatedAt']);

/** The status of an address a version does not have. */
const NOT_FOUND = 404;

/** At most so many missing values are listed per part. */
const LISTED = 10;

async function admin(path) {
    const response = await fetch(`${BASE}/api/admin/${path}`, { headers: { Authorization: `Bearer ${TOKEN}` } });
    if (!response.ok) {
        throw new Error(`/api/admin/${path}: ${response.status}`);
    }
    return response.json();
}

/** Every text in a JSON value, however deep. */
function texts(value) {
    if (typeof value === 'string') {
        return value.trim() ? [value] : [];
    }
    if (value === null || typeof value !== 'object') {
        return [];
    }
    return Object.entries(value).flatMap(([field, inner]) => (SAVED_AT.has(field) ? [] : texts(inner)));
}

/** The path a part is read from: the old one while the version still has it. */
async function pathOf({ path, insteadOf }) {
    if (!insteadOf) {
        return path;
    }
    const old = await fetch(`${BASE}/api/admin/${insteadOf}`, { headers: { Authorization: `Bearer ${TOKEN}` } });
    return old.status === NOT_FOUND ? path : insteadOf;
}

async function content(part) {
    const { detail, below } = part;
    const path = await pathOf(part);
    const list = await admin(path);
    if (!detail && !below) {
        return texts(list);
    }
    const found = texts(list);
    for (const entry of list) {
        found.push(...texts(await admin(`${path}/${entry.id}${below ?? ''}`)));
    }
    return found;
}

/** The addresses in the sitemap that answer — without the host, one line "address status" each. */
async function website() {
    const sitemap = await (await fetch(`${BASE}/sitemap.xml`)).text();
    // the content of each <loc>: ✓ <loc>http://localhost/team/</loc> ✗ <lastmod>2026-12-23</lastmod>
    const addresses = [...sitemap.matchAll(/<loc>([^<]+)<\/loc>/g)].map(([, address]) => new URL(address).pathname);
    if (addresses.length === 0) {
        throw new Error('the sitemap is empty: no page is online');
    }
    const answers = [];
    for (const address of addresses) {
        answers.push(`${address} ${(await fetch(BASE + address)).status}`);
    }
    return answers;
}

async function inventory() {
    const parts = {};
    for (const part of CONTENT) {
        parts[part.path] = [...new Set(await content(part))];
    }
    parts.website = await website();
    return parts;
}

const [, , action, file] = process.argv;
const now = await inventory();
if (action === 'save') {
    await writeFile(file, JSON.stringify(now));
} else {
    const before = JSON.parse(await readFile(file, 'utf8'));
    let lost = false;
    for (const [part, values] of Object.entries(before)) {
        const there = new Set(now[part]);
        const missing = values.filter(value => !there.has(value));
        if (missing.length > 0) {
            lost = true;
            console.error(`    ${part}: ${missing.length} fehlen, z. B.\n      ${missing.slice(0, LISTED).join('\n      ')}`);
        }
    }
    process.exitCode = lost ? 1 : 0;
}
