/*
 * Icons for the website (cards): a chosen set of Tabler Icons (MIT, https://tabler.io/icons), written as the inner
 * SVG of each icon to icons/site-icons.json — core puts them inline into the page (nothing is loaded from elsewhere),
 * the admin shows them in the icon choice. Only the drawing elements and their geometry are taken over.
 *
 *   npm pack @tabler/icons@3 && tar -xzf tabler-icons-*.tgz
 *   node services/design-system/scripts/generate-site-icons.mjs package/tabler-nodes-outline.json
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

/** Grouped roughly by the kind of website: health, people and places, contact, trust, nature, trades, more. */
export const SITE_ICONS = [
    'stethoscope', 'heartbeat', 'first-aid-kit', 'pill', 'dental', 'eye', 'brain', 'bone', 'baby-carriage',
    'clipboard-heart', 'accessible', 'heart',
    'user', 'users', 'home', 'building', 'briefcase',
    'phone', 'mail', 'map-pin', 'clock', 'calendar', 'message', 'info-circle',
    'circle-check', 'shield-check', 'star', 'award', 'sparkles',
    'leaf', 'tree', 'sun',
    'tool', 'hammer', 'paint', 'scissors', 'truck', 'car', 'bike',
    'shopping-bag', 'gift', 'currency-euro', 'coffee', 'chef-hat', 'bed', 'school', 'book', 'music', 'ball-football', 'camera',
    'paw', 'wifi',
];

const ELEMENTS = new Set(['path', 'circle', 'rect', 'line', 'polyline', 'ellipse']);
const ATTRIBUTES = new Set(['d', 'cx', 'cy', 'r', 'rx', 'ry', 'x', 'y', 'width', 'height', 'x1', 'y1', 'x2', 'y2', 'points']);
const SAFE = /^[0-9a-zA-Z .,\-]*$/;

const nodes = JSON.parse(readFileSync(process.argv[2], 'utf8'));
const icons = {};
for (const name of SITE_ICONS) {
    if (!nodes[name]) {
        throw new Error(`no icon "${name}"`);
    }
    icons[name] = nodes[name]
        // the invisible 24×24 box of every Tabler icon is not needed
        .filter(([tag, attrs]) => ELEMENTS.has(tag) && attrs.d !== 'M0 0h24v24H0z')
        .map(([tag, attrs]) => `<${tag} ${Object.entries(attrs)
            .filter(([key, value]) => ATTRIBUTES.has(key) && SAFE.test(String(value)))
            .map(([key, value]) => `${key}="${value}"`).join(' ')}/>`)
        .join('');
}
const out = join(dirname(fileURLToPath(import.meta.url)), '..', 'icons', 'site-icons.json');
writeFileSync(out, JSON.stringify(icons, null, 1) + '\n');
console.log(`${SITE_ICONS.length} icons written to icons/site-icons.json`);
