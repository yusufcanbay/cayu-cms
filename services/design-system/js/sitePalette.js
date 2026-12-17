import { argbFromHex, hexFromArgb, Hct, SchemeFidelity, SchemeTonalSpot, SchemeVibrant, MaterialDynamicColors } from './libs/material-color-utilities.js';
import DESIGN_CHOICES from '../design-choices.json' with { type: 'json' };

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

/*
 * The seed colours of Google's official Material 3 demo (flutter/samples material_3_demo, ColorSeed): M3 Baseline,
 * Indigo, Blue, Teal, Green, Yellow, Orange, Deep Orange, Pink — the 500 shades of the Material colour palette —
 * plus more of that palette that small websites like (red, purple, cyan, amber, lime, brown, blue grey).
 * The keys stay the same as before where a colour stayed (saved designs keep their colour).
 */
export const SITE_COLORS = [
    { key: 'violet',     seed: '#6750a4' },   // M3 Baseline — the Material 3 default
    { key: 'indigo',     seed: '#3f51b5' },
    { key: 'blue',       seed: '#2196f3' },
    { key: 'cyan',       seed: '#00bcd4' },
    { key: 'teal',       seed: '#009688' },
    { key: 'green',      seed: '#4caf50' },
    { key: 'olive',      seed: '#cddc39' },   // Material lime
    { key: 'yellow',     seed: '#ffeb3b' },
    { key: 'amber',      seed: '#ffc107' },
    { key: 'orange',     seed: '#ff9800' },
    { key: 'deeporange', seed: '#ff5722' },
    { key: 'red',        seed: '#f44336' },
    { key: 'pink',       seed: '#e91e63' },
    { key: 'purple',     seed: '#9c27b0' },
    { key: 'terracotta', seed: '#a8472f' },   // warm red-brown, its containers come out rosé (boutiques, bridal, cafés)
    { key: 'brown',      seed: '#795548' },
    { key: 'slate',      seed: '#607d8b' },   // Material blue grey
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
    ['error', 'surface', 4.5],                           // the star of a required form field
    ['error', 'surfaceContainerLow', 4.5],               // the star in a form on a card
    ['onSurface', 'surfaceContainerLow', 4.5],           // cards, FAQ
    ['onSurfaceVariant', 'surfaceContainerLow', 4.5],    // dates, roles on cards
    ['primary', 'surfaceContainerLow', 4.5],             // links on cards
    ['primary', 'surfaceContainerLowest', 4.5],          // links on cards inside tiles
    ['onSurface', 'surfaceContainerLowest', 4.5],        // text on cards inside tiles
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

/**
 * Background of the pages (design setting): "tinted" = M3 as computed (surfaces with a hint of the colour), "white" =
 * the same tones without colour (the page itself pure white), "colored" = more of the colour in every surface. Only
 * the surface roles change; their tones stay, so text keeps its contrast (checked anyway).
 */
export const BACKGROUNDS = DESIGN_CHOICES.background.values;
export const SURFACE_ROLES = ['surface', 'surfaceDim', 'surfaceBright', 'surfaceContainerLowest', 'surfaceContainerLow',
    'surfaceContainer', 'surfaceContainerHigh', 'surfaceContainerHighest'];
const COLORED_CHROMA = 16;
// "colored" surfaces are a little darker: near white there is hardly room for colour (tone 98 stays almost white)
const COLORED_TONE_SHIFT = 3;

/** The colour that marks a variant in the admin's colour dots: "brand" shows the chosen colour itself (its tiles). */
export function markColor(variant, colors) {
    return variant === 'brand' ? colors.primaryContainer : colors.primary;
}

function luminance(hex) {
    const [red, green, blue] = [1, 3, 5].map(offset => parseInt(hex.slice(offset, offset + 2), 16) / 255)
        .map(channel => channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4);
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
}

export function contrast(first, second) {
    const [light, dark] = [luminance(first), luminance(second)].sort((one, other) => other - one);
    return (light + 0.05) / (dark + 0.05);
}

export const cssName = role => '--md-sys-color-' + role.replace(/[A-Z]/g, letter => '-' + letter.toLowerCase());

/**
 * High contrast for visitors who ask for it in their system (prefers-contrast: more): the same scheme with the
 * Material 3 contrast level 1 — every pair then needs 7:1 (WCAG AAA).
 */
export const HIGH_CONTRAST_LEVEL = 1;
export const HIGH_MINIMUM = 7;

/**
 * All roles of one variant for a seed colour: { primary: '#…', … }; contrastLevel 0 = standard, 1 = high. The accent
 * (tertiary) roles: with an own accent colour its primary roles in the same scheme (so "brand" shows it exactly),
 * otherwise with accentFrom the primary ones of that scheme.
 */
export function scheme(seed, Scheme = SchemeTonalSpot, contrastLevel = 0, accentFrom = null, accentSeed = null) {
    const roles = schemeRoles(seed, Scheme, contrastLevel);
    const accent = accentSeed ? schemeRoles(accentSeed, Scheme, contrastLevel)
        : accentFrom ? schemeRoles(seed, accentFrom, contrastLevel) : null;
    if (accent) {
        Object.entries(ACCENT_ROLES).forEach(([role, from]) => { roles[role] = accent[from]; });
    }
    return roles;
}

/** The surface roles of a palette for a background (null for "tinted" — the palette as it is). */
export function withBackground(colors, seed, background) {
    if (background === 'tinted') {
        return null;
    }
    const hue = Hct.fromInt(argbFromHex(seed)).hue;
    const chroma = background === 'white' ? 0 : COLORED_CHROMA;
    return Object.fromEntries(SURFACE_ROLES.map((role) => {
        const computed = Hct.fromInt(argbFromHex(colors[role])).tone;
        // the lowest container stays white (form fields, cards on tiles); "white" makes the page itself pure white
        const tone = role === 'surfaceContainerLowest' ? 100
            : background === 'white' ? (role === 'surface' || role === 'surfaceBright' ? 100 : computed)
                : computed - COLORED_TONE_SHIFT;
        const shade = Hct.from(hue, chroma, tone);
        return [role, hexFromArgb(shade.toInt())];
    }));
}

function schemeRoles(seed, Scheme, contrastLevel) {
    const dynamicScheme = new Scheme(Hct.fromInt(argbFromHex(seed)), false, contrastLevel);
    return Object.fromEntries(ROLES.map(role => [role, hexFromArgb(MaterialDynamicColors[role].getArgb(dynamicScheme))]));
}

/**
 * Every variant for a seed, each also in high contrast — { calm, calmHigh, vivid, vividHigh, brand, brandHigh } — and
 * for each the surfaces of the other backgrounds: { 'calm-white': {surface roles}, 'calm-colored': …, … }. With an
 * accent colour the accent roles come from it.
 */
export function palettes(seed, accent = null) {
    const result = {};
    for (const { key, Scheme, accentFrom } of VARIANTS) {
        for (const [name, level] of [[key, 0], [`${key}High`, HIGH_CONTRAST_LEVEL]]) {
            const colors = scheme(seed, Scheme, level, accentFrom, accent);
            result[name] = colors;
            BACKGROUNDS.filter(background => background !== 'tinted')
                .forEach((background) => { result[`${name}-${background}`] = withBackground(colors, seed, background); });
        }
    }
    return result;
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

/**
 * Failures of all palettes of a seed (see palettes) — the high ones checked with HIGH_MINIMUM, the surfaces of a
 * background together with the palette they belong to.
 */
export function paletteFailures(computed) {
    return Object.entries(computed).flatMap(([key, colors]) => {
        const [base, background] = key.split('-');
        const merged = background ? { ...computed[base], ...colors } : colors;
        return contrastFailures(merged, base.endsWith('High')).map(failure => `${key}: ${failure}`);
    });
}
