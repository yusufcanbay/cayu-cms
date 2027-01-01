import { SITE_COLORS, paletteFailures, palettes } from '../../../../../design-system/js/sitePalette.js';

/** The main colour chosen with the picker (its key among the colours). */
export const CUSTOM = 'custom';

/** Too weak a contrast, as an error kept in the store (errorInfo): its text is errors.design.lowContrast. */
export const LOW_CONTRAST = { code: 'design.lowContrast', details: {}, cancelled: false, fallbackKey: 'errors.generic' };

/** The colour the palettes come from: the own one, or the one of the preset colour. */
function seedOf(design) {
    if (design.color === CUSTOM) {
        return design.customColor;
    }
    return SITE_COLORS.find(color => color.key === design.color)?.seed;
}

/**
 * The design with the changes of a colour. Palettes are computed here — the same code as for the preset colours, every
 * variant also in high contrast and with the surfaces of every background — for an own colour or an accent colour, and
 * checked for contrast (the server checks again). A preset colour without an accent needs none (computed: false).
 * rejected: a pair is too weak, the design stays as it was.
 */
export function withColors(design, changes) {
    const changed = { ...design, ...changes };
    const seed = seedOf(changed);
    if (!seed || (changed.color !== CUSTOM && !changed.accentColor)) {
        return { design: changed, computed: false, rejected: false };
    }
    const computed = palettes(seed, changed.accentColor ?? null);
    if (paletteFailures(computed).length) {
        return { design, computed: true, rejected: true };
    }
    return { design: { ...changed, customPalettes: computed }, computed: true, rejected: false };
}

/** Something chosen that is not on the website yet. The palettes are left out: they only follow from the colours, and stay stored for later. */
export function differs(draft, saved) {
    const keys = Object.keys({ ...saved, ...draft }).filter(key => key !== 'customPalettes');
    return keys.some(key => (draft[key] ?? null) !== (saved[key] ?? null));
}

/** An accent colour of its own: one that is none of the preset colours. */
export const ownAccent = (design) => Boolean(design.accentColor) && !SITE_COLORS.some(({ seed }) => seed === design.accentColor);

/** What the preview shows first: the home page (else the first page) in the default language, else in its first language. */
export function previewChoice(pages, homeId, site) {
    const page = pages.find(candidate => candidate.id === homeId) ?? pages[0] ?? null;
    if (!page) {
        return { pageId: null, view: null };
    }
    let view = Object.keys(page.translations ?? {})[0];
    if (page.translations[site.defaultLanguage]) {
        view = site.defaultLanguage;
    }
    return { pageId: page.id, view };
}
