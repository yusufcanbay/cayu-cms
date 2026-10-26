import { argbFromHex, hexFromArgb, Hct, SchemeTonalSpot, SchemeVibrant, MaterialDynamicColors } from './libs/material-color-utilities.js';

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
];

export const VARIANTS = [
    { key: 'calm', suffix: '', name: 'calm (M3 Tonal Spot)', Scheme: SchemeTonalSpot },
    { key: 'vivid', suffix: '-vivid', name: 'vivid (M3 Vibrant)', Scheme: SchemeVibrant },
];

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

/** All roles of one variant for a seed colour: { primary: '#…', … }. */
export function scheme(seed, Scheme = SchemeTonalSpot) {
    const s = new Scheme(Hct.fromInt(argbFromHex(seed)), false, 0);
    return Object.fromEntries(ROLES.map(role => [role, hexFromArgb(MaterialDynamicColors[role].getArgb(s))]));
}

/** Both variants for a seed: { calm: {…}, vivid: {…} }. */
export function palettes(seed) {
    return Object.fromEntries(VARIANTS.map(({ key, Scheme }) => [key, scheme(seed, Scheme)]));
}

/** Pairs with too little contrast, e.g. ['onPrimary on primary = 3.90 (needs 4.5)'] — empty when all pass. */
export function contrastFailures(colors) {
    return PAIRS.filter(([fg, bg, min]) => contrast(colors[fg], colors[bg]) < min)
        .map(([fg, bg, min]) => `${fg} on ${bg} = ${contrast(colors[fg], colors[bg]).toFixed(2)} (needs ${min})`);
}
