/*
 * Icons for the website (cards): a chosen set of Tabler Icons (MIT, https://tabler.io/icons), written as the inner
 * SVG of each icon (with the groups and the <svg> frame around them) to icons/site-icons.json — core puts them inline into the page (nothing is loaded from elsewhere),
 * the admin shows them in the icon choice. Only the drawing elements and their geometry are taken over. Beside them the icons of the social media
 * platforms in contracts/social.json (Tabler's brand-<key>, "other" the link icon) — for the links in the footer, not for the icon choice.
 *
 *   npm pack @tabler/icons@3 && tar -xzf tabler-icons-*.tgz
 *   node services/design-system/scripts/generate-site-icons.mjs package/tabler-nodes-outline.json
 */
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

/**
 * Grouped for the admin's icon choice; general and health first (most websites are practices and small businesses).
 */
export const SITE_ICON_GROUPS = {
    general: ['phone', 'phone-call', 'device-mobile', 'mail', 'mail-opened', 'address-book', 'message', 'messages', 'whatsapp', 'map-pin', 'map', 'route',
        'clock', 'calendar', 'calendar-event', 'calendar-time', 'alarm', 'hourglass', 'info-circle', 'help-circle',
        'at', 'world', 'language', 'link', 'circle-check', 'check', 'star', 'heart', 'thumb-up', 'plus',
        'arrow-right', 'search', 'settings', 'bell', 'flag', 'bookmark', 'wifi', 'shield', 'rocket', 'target',
        'infinity', 'list-check', 'clipboard-list', 'list-details', 'news', 'speakerphone', 'photo', 'file-download',
        'tag', 'license', 'id-badge-2'],
    health: ['stethoscope', 'heartbeat', 'heart-rate-monitor', 'activity', 'first-aid-kit', 'medical-cross',
        'prescription', 'pill', 'vaccine', 'dental', 'eye', 'eyeglass', 'ear', 'brain', 'bone', 'lungs', 'virus',
        'thermometer', 'bandage', 'droplet-heart', 'wheelchair', 'accessible', 'walk', 'old', 'baby-carriage',
        'clipboard-heart', 'report-medical', 'nurse', 'emergency-bed', 'bed', 'bath', 'massage', 'yoga', 'ambulance',
        'building-hospital', 'dna', 'microscope', 'mood-smile', 'mood-heart', 'hand-stop'],
    people: ['user', 'users', 'users-group', 'user-check', 'user-heart', 'friends', 'man', 'woman', 'mood-kid',
        'baby-bottle', 'heart-handshake', 'home-heart'],
    places: ['home', 'building', 'building-store', 'building-church', 'building-bank', 'building-community',
        'school', 'tent', 'parking', 'door', 'key', 'stairs'],
    business: ['briefcase', 'shopping-bag', 'currency-euro', 'credit-card', 'cash', 'receipt', 'report-money', 'chart-bar',
        'chart-line', 'presentation', 'file-text', 'file-certificate', 'signature', 'scale', 'gavel', 'shield-check',
        'lock', 'certificate', 'award', 'trophy'],
    trades: ['tool', 'tools', 'hammer', 'paint', 'brush', 'ruler-measure', 'bolt', 'plug', 'bulb', 'droplet',
        'flame', 'air-conditioning', 'solar-panel', 'wall', 'crane', 'truck', 'forklift', 'package', 'box',
        'recycle', 'trash'],
    travel: ['car', 'truck-delivery', 'bus', 'bike', 'motorbike', 'plane', 'train', 'ship', 'gas-station',
        'steering-wheel', 'luggage'],
    food: ['coffee', 'cup', 'glass-full', 'beer', 'bottle', 'pizza', 'bread', 'cake', 'cookie', 'salad', 'soup',
        'meat', 'fish', 'egg', 'apple', 'carrot', 'chef-hat', 'tools-kitchen-2', 'ice-cream'],
    nature: ['leaf', 'plant', 'plant-2', 'flower', 'tree', 'trees', 'seedling', 'sun', 'moon', 'cloud', 'snowflake',
        'umbrella', 'mountain', 'paw', 'dog', 'cat', 'horse', 'feather', 'butterfly'],
    leisure: ['ball-football', 'ball-basketball', 'ball-tennis', 'ball-volleyball', 'swimming', 'run', 'barbell',
        'music', 'microphone', 'palette', 'camera', 'movie', 'book', 'books', 'puzzle', 'device-gamepad', 'ticket',
        'confetti', 'gift', 'balloon', 'christmas-tree'],
    care: ['scissors', 'cut', 'spray', 'perfume', 'wash', 'shirt', 'hanger', 'ironing', 'wash-machine', 'sparkles',
        'diamond', 'crown'],
};

/** Icons of the choice that are a brand: Tabler names them brand-<key>. WhatsApp: many small businesses take enquiries there, on a button or card. */
const BRANDS = new Set(['whatsapp']);

/**
 * The attributes of the <svg> around each icon — the drawing style of Tabler's outline icons (24×24, lines 2 wide, round ends) in the text colour.
 * Written beside the icons, so core and the admin wrap them the same way; whether an icon is decoration (aria-hidden) each decides itself.
 */
const FRAME = 'xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" '
    + 'stroke-width="2" stroke-linecap="round" stroke-linejoin="round"';

const ELEMENTS = new Set(['path', 'circle', 'rect', 'line', 'polyline', 'ellipse']);
const ATTRIBUTES = new Set(['d', 'cx', 'cy', 'r', 'rx', 'ry', 'x', 'y', 'width', 'height', 'x1', 'y1', 'x2', 'y2', 'points']);
const SAFE = /^[0-9a-zA-Z .,\-]*$/;

const here = dirname(fileURLToPath(import.meta.url));
const nodes = JSON.parse(readFileSync(process.argv[2], 'utf8'));

/** The inner SVG of a Tabler icon: only its drawing elements with their geometry. */
function inner(name) {
    if (!nodes[name]) {
        throw new Error(`no icon "${name}"`);
    }
    return nodes[name]
        // the invisible 24×24 box of every Tabler icon is not needed
        .filter(([tag, attrs]) => ELEMENTS.has(tag) && attrs.d !== 'M0 0h24v24H0z')
        .map(([tag, attrs]) => `<${tag} ${Object.entries(attrs)
            .filter(([key, value]) => ATTRIBUTES.has(key) && SAFE.test(String(value)))
            .map(([key, value]) => `${key}="${value}"`).join(' ')}/>`)
        .join('');
}

const icons = {};
for (const name of Object.values(SITE_ICON_GROUPS).flat()) {
    icons[name] = inner(BRANDS.has(name) ? `brand-${name}` : name);
}
const platforms = JSON.parse(readFileSync(join(here, '..', '..', 'contracts', 'social.json'), 'utf8')).platforms;
const social = {};
for (const key of Object.keys(platforms)) {
    social[key] = inner(key === 'other' ? 'link' : `brand-${key}`);
}
const out = join(here, '..', 'icons', 'site-icons.json');
writeFileSync(out, JSON.stringify({ frame: FRAME, groups: SITE_ICON_GROUPS, icons, social }, null, 1) + '\n');
console.log(`${Object.keys(icons).length} icons in ${Object.keys(SITE_ICON_GROUPS).length} groups and ${Object.keys(social).length} social icons written to icons/site-icons.json`);
