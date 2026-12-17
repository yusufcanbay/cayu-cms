import { COMPONENT_PLACE, FOOTER_COLUMNS, FOOTER_TONES } from '../../../shared/contracts.js';
import { socialBody, socialRow } from '../../settings/entity/social.js';

/*
 * The footer of every page as the editor holds it (ticket #45) — pure functions, no DOM. In the store it looks like a
 * page ({ content: { blocks } }), so the changes of a block (EditorSlice) work on it as on the page; legal: the pages
 * of the legal notice and the privacy policy; social: the rows of the social media profiles ({ platform, url, chosen }) — a draft like the rest,
 * online when the footer is published; changed: the draft differs from the footer online.
 */

/** The start of the id of a block added to the footer (a page's blocks are b1, b2 …): never the same as one of the page. */
export const FOOTER_ID_PREFIX = 'footer-';

/** The footer the server answered ({ footer: { blocks, legal, columns, tone, social }, changed }) as the editor holds it. */
export function footerOf({ footer, changed }) {
    return { content: { blocks: footer.blocks ?? [] }, legal: { imprint: null, privacy: null, ...(footer.legal ?? {}) }, columns: columnsOf(footer.columns),
        tone: toneOf(footer.tone), social: (footer.social ?? []).map(socialRow), changed: Boolean(changed) };
}

/** As many columns as fit: the first choice, stored by leaving the number out. */
export const AUTO_COLUMNS = FOOTER_COLUMNS[0];

/** The choice of columns of a stored footer: one of FOOTER_COLUMNS ("auto", "1" … "4"). ✓ 3 → "3"  ✓ none → "auto"  ✗ 9 → "auto" */
export function columnsOf(stored) {
    const choice = String(stored ?? AUTO_COLUMNS);
    return FOOTER_COLUMNS.includes(choice) ? choice : AUTO_COLUMNS;
}

/** Light like the page: the first tone, stored by leaving it out. */
export const LIGHT_TONE = FOOTER_TONES[0];

/** The tone of a stored footer: one of FOOTER_TONES. ✓ "dark" → "dark"  ✓ none → "light"  ✗ "black" → "light" */
export function toneOf(stored) {
    return FOOTER_TONES.includes(stored) ? stored : LIGHT_TONE;
}

/** The block of the website's social media links: the profiles are kept with the footer, the block only says where they stand (ticket #45). */
const SOCIAL_BLOCK = 'footer-social';

/**
 * What a save of the footer sends: the number of columns as a number, none for as many as fit; the tone, none for light; the profiles with an address; the social media
 * block without values (an older draft may still carry profiles of its own).
 */
export function footerForSaving(footer) {
    const blocks = footer.content.blocks.map(block => (block.type === SOCIAL_BLOCK && block.data ? { ...block, data: {} } : block));
    const saved = { blocks, legal: footer.legal, social: socialBody(footer.social ?? []) };
    if (footer.columns && footer.columns !== AUTO_COLUMNS) {
        saved.columns = Number(footer.columns);
    }
    if (footer.tone && footer.tone !== LIGHT_TONE) {
        saved.tone = footer.tone;
    }
    return saved;
}

/** Whether a block belongs to the footer (not to the page). */
export function inFooter(footer, blockId) {
    return Boolean(footer?.content.blocks.some(block => block.id === blockId));
}

/** What a change is about: the footer (payload.footer, or one of its blocks) or the page. */
export function holderOf(page, footer, payload) {
    if (footer && (payload.footer === true || inFooter(footer, payload.blockId))) {
        return footer;
    }
    return page;
}

/** An id for a new block of the footer that none of its blocks has yet. ✓ footer-3  ✗ b3 */
export function footerBlockId(blocks) {
    const used = new Set(blocks.map(block => block.id));
    let next = blocks.length + 1;
    while (used.has(`${FOOTER_ID_PREFIX}${next}`)) {
        next++;
    }
    return `${FOOTER_ID_PREFIX}${next}`;
}

/** Two tops closer than this (pixels) are one row: rounding of the layout, never a row of its own. */
const SAME_ROW = 1;

/**
 * Whether the block at {@code index} stands side by side with the one before or after it ({@code tops}: the top of each block of the footer, in
 * their order) — then it moves left and right, else (a full-width row, one below the other) up and down. ✓ [0, 0, 80] at 0  ✗ [0, 0, 80] at 2
 */
export function besideNeighbour(tops, index) {
    const near = (other) => other >= 0 && other < tops.length && Math.abs(tops[other] - tops[index]) < SAME_ROW;
    return near(index - 1) || near(index + 1);
}

/** The components of one place (COMPONENT_PLACE.PAGE or .FOOTER); a schema without place belongs to the page. */
export function schemasOf(schemas, place) {
    return schemas.filter(schema => (schema.place ?? COMPONENT_PLACE.PAGE) === place);
}
