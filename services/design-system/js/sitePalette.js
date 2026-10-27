import { argbFromHex, hexFromArgb, Hct, SchemeFidelity, SchemeTonalSpot, SchemeVibrant, MaterialDynamicColors } from './libs/material-color-utilities.js';

/*
 * Website palettes after Material 3 — shared by the palette script (preset colours, at build time) and the admin
 * (an own colour, the moment it is chosen). Two variants: "calm" = M3 Tonal Spot (the M3 default: muted primary,
 * pastel containers), "vivid" = M3 Vibrant (same hue, stronger colour). Both keep the hue of the seed (the M3
 * variant "Expressive" turns it — blue would become green). The server checks the same pairs again
 * (css/colors/check.json, written by the script).
 */

export const ROLES = [
    'primary', 'onPrimary', 'primaryContainer', 'onPrimaryContainer',
    'secondary', 'onSecondary', 'secondaryContainer', 'onSecondaryContainer',
    'tertiary', 'onTertiary', 'tertiaryContainer', 'onTertiaryContainer',
    'error', 'onError', 'errorContainer', 'onErrorContainer',
    'surface', 'onSurface', 'surfaceVariant', 'onSurfaceVariant',
    'surfaceDim', 'surfaceBright',
    'surfaceContainerLowest', 'surfaceContainerLow', 'surfaceContainer',
    'surfaceContainerHigh', 'surfaceContainerHighest',
    'outline', 'outlineVariant',
    'inverseSurface', 'inverseOnSurface', 'inversePrimary',
    'scrim', 'shadow',
];

/** Pairs the themes put on top of each other: [foreground, background, minimum ratio]. */
export const PAIRS = [
    ['onPrimary', 'primary', 4.5],                       // filled buttons, skip link
    ['onPrimaryContainer', 'primaryContainer', 4.5],     // "primary" background tiles, hero
    ['onSecondaryContainer', 'secondaryContainer', 4.5], // tonal buttons, active menu entry (pill)
    ['onTertiaryContainer', 'tertiaryContainer', 4.5],   // "accent" background tiles
    ['onSurface', 'surface', 4.5],                       // body text
    ['onSurfaceVariant', 'surface', 4.5],                // secondary text
    ['primary', 'surface', 4.5],                         // links
    ['onSurface', 'surfaceContainerLow', 4.5],           // cards, FAQ
    ['onSurfaceVariant', 'surfaceContainerLow', 4.5],    // dates, roles on cards
    ['primary', 'surfaceContainerLow', 4.5],             // links on cards
    ['primary', 'surfaceContainerLowest', 4.5],          // links on cards inside tiles
    ['onSurface', 'surfaceContainer', 4.5],              // footer, open sub menu
    ['primary', 'surfaceContainer', 4.5],                // current entry in the open sub menu
    ['onSurfaceVariant', 'surfaceContainer', 4.5],       // footer links
    ['onSurface', 'surfaceContainerHighest', 4.5],       // accent background (Solide)
    ['inverseOnSurface', 'inverseSurface', 4.5],         // dark header and footer (Solide)
    ['inversePrimary', 'inverseSurface', 4.5],           // current menu entry in a dark header (Solide)
    ['outline', 'surface', 3],                           // borders of controls (non-text contrast)
    ['outline', 'surfaceContainer', 3],                  // buttons in the header (menu, easy language, languages)
    ['outline', 'surfaceContainerLowest', 3],            // form fields: border against their own fill
];

export const VARIANTS = [
    { key: 'calm', suffix: '', name: 'calm (M3 Tonal Spot)', Scheme: SchemeTonalSpot },
    { key: 'vivid', suffix: '-vivid', name: 'vivid (M3 Vibrant)', Scheme: SchemeVibrant },
    // the chosen colour itself on tiles and the hero (primary container = the seed), e.g. the colour of a logo; its
    // accent is a soft version of the same colour (Tonal Spot's primary) — Fidelity's own tertiary is the complement,
    // which turns accent tiles of a yellow into a glaring cyan
    { key: 'brand', suffix: '-brand', name: 'brand (M3 Fidelity)', Scheme: SchemeFidelity, accentFrom: SchemeTonalSpot },
];

const ACCENT_ROLES = { tertiary: 'primary', onTertiary: 'onPrimary', tertiaryContainer: 'primaryContainer',
    onTertiaryContainer: 'onPrimaryContainer' };

/** The colour that marks a variant in the admin's colour dots: "brand" shows the chosen colour itself (its tiles). */
export function markColor(variant, colors) {
    return variant === 'brand' ? colors.primaryContainer : colors.primary;
}

function luminance(hex) {
    const [r, g, b] = [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16) / 255)
        .map(c => c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4);
    return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

export function contrast(a, b) {
    const [light, dark] = [luminance(a), luminance(b)].sort((x, y) => y - x);
    return (light + 0.05) / (dark + 0.05);
}

export const cssName = role => '--md-sys-color-' + role.replace(/[A-Z]/g, c => '-' + c.toLowerCase());

/**
 * High contrast for visitors who ask for it in their system (prefers-contrast: more): the same scheme with the
 * Material 3 contrast level 1 — every pair then needs 7:1 (WCAG AAA).
 */
export const HIGH_CONTRAST_LEVEL = 1;
export const HIGH_MINIMUM = 7;

/**
 * All roles of one variant for a seed colour: { primary: '#…', … }; contrastLevel 0 = standard, 1 = high. With
 * accentFrom the accent (tertiary) roles are the primary ones of that scheme.
 */
export function scheme(seed, Scheme = SchemeTonalSpot, contrastLevel = 0, accentFrom = null) {
    const roles = schemeRoles(seed, Scheme, contrastLevel);
    if (accentFrom) {
        const accent = schemeRoles(seed, accentFrom, contrastLevel);
        Object.entries(ACCENT_ROLES).forEach(([role, from]) => { roles[role] = accent[from]; });
    }
    return roles;
}

function schemeRoles(seed, Scheme, contrastLevel) {
    const s = new Scheme(Hct.fromInt(argbFromHex(seed)), false, contrastLevel);
    return Object.fromEntries(ROLES.map(role => [role, hexFromArgb(MaterialDynamicColors[role].getArgb(s))]));
}

/** Every variant for a seed, each also in high contrast: { calm, calmHigh, vivid, vividHigh, brand, brandHigh }. */
export function palettes(seed) {
    return Object.fromEntries(VARIANTS.flatMap(({ key, Scheme, accentFrom }) => [
        [key, scheme(seed, Scheme, 0, accentFrom)],
        [`${key}High`, scheme(seed, Scheme, HIGH_CONTRAST_LEVEL, accentFrom)],
    ]));
}

/**
 * Pairs with too little contrast, e.g. ['onPrimary on primary = 3.90 (needs 4.5)'] — empty when all pass. A high
 * contrast palette needs HIGH_MINIMUM for every pair.
 */
export function contrastFailures(colors, high = false) {
    const needed = (min) => (high ? HIGH_MINIMUM : min);
    return PAIRS.filter(([fg, bg, min]) => contrast(colors[fg], colors[bg]) < needed(min))
        .map(([fg, bg, min]) => `${fg} on ${bg} = ${contrast(colors[fg], colors[bg]).toFixed(2)} (needs ${needed(min)})`);
}

/** Failures of all palettes of a seed (see palettes) — the high ones checked with HIGH_MINIMUM. */
export function paletteFailures(computed) {
    return Object.entries(computed).flatMap(([key, colors]) => contrastFailures(colors, key.endsWith('High')));
}
