/*
 * Colour palettes for websites: Material 3 light schemes per preset seed colour, written as CSS — the generated
 * website needs no JavaScript for colours. Two variants, chosen in the design settings:
 *   css/colors/<key>.css        "calm"  = M3 Tonal Spot (the M3 default: muted primary, pastel containers)
 *   css/colors/<key>-vivid.css  "vivid" = M3 Vibrant (same hue, stronger colour, livelier accents)
 * Both keep the hue of the seed (the M3 variant "Expressive" turns it — blue would become green).
 * Every palette is checked for WCAG AA contrast of the colour pairs the themes use; a failing palette stops the
 * script (and must not be offered). Also writes css/color-swatches.css: one class per colour for the admin
 * colour picker (no inline styles), and css/colors/index.json (the keys, read by core for the admin).
 *
 *   node services/design-system/scripts/generate-site-colors.mjs
 */
import { writeFileSync, mkdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { argbFromHex, hexFromArgb, Hct, SchemeTonalSpot, SchemeVibrant, MaterialDynamicColors } from '../js/libs/material-color-utilities.js';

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
    { key: 'brown',      seed: '#795548' },
    { key: 'slate',      seed: '#607d8b' },   // Material blue grey
];

const ROLES = [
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
const PAIRS = [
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

const VARIANTS = [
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

const cssName = role => '--md-sys-color-' + role.replace(/[A-Z]/g, c => '-' + c.toLowerCase());

export function scheme(seed, Scheme = SchemeTonalSpot) {
    const s = new Scheme(Hct.fromInt(argbFromHex(seed)), false, 0);
    return Object.fromEntries(ROLES.map(role => [role, hexFromArgb(MaterialDynamicColors[role].getArgb(s))]));
}

const here = dirname(fileURLToPath(import.meta.url));
if (process.argv[1] === fileURLToPath(import.meta.url)) {
    const out = join(here, '..', 'css', 'colors');
    mkdirSync(out, { recursive: true });
    const failures = [];
    const sketches = [];
    for (const { key, seed } of SITE_COLORS) {
        for (const { key: variant, suffix, name, Scheme } of VARIANTS) {
            const colors = scheme(seed, Scheme);
            // the admin shows each variant with three of its colours
            sketches.push(`.cayu-scheme--${key}-${variant} { --cayu-scheme-1: ${colors.primary}; `
                + `--cayu-scheme-2: ${colors.secondaryContainer}; --cayu-scheme-3: ${colors.tertiaryContainer}; }`);
            for (const [fg, bg, min] of PAIRS) {
                const ratio = contrast(colors[fg], colors[bg]);
                if (ratio < min) {
                    failures.push(`${key}${suffix}: ${fg} on ${bg} = ${ratio.toFixed(2)} (needs ${min})`);
                }
            }
            const lines = ROLES.map(role => `    ${cssName(role)}: ${colors[role]};`).join('\n');
            writeFileSync(join(out, `${key}${suffix}.css`),
                `/* Generated by scripts/generate-site-colors.mjs — palette "${key}", ${name}, seed ${seed}, WCAG AA checked. Do not edit. */\n:root {\n${lines}\n}\n`);
        }
    }
    writeFileSync(join(out, 'index.json'), JSON.stringify(SITE_COLORS.map(({ key }) => key)) + '\n');
    const swatches = [...SITE_COLORS.map(({ key, seed }) => `.cayu-swatch--${key} { --cayu-swatch-color: ${seed}; }`), ...sketches]
        .join('\n');
    writeFileSync(join(here, '..', 'css', 'color-swatches.css'),
        `/* Generated by scripts/generate-site-colors.mjs — colour picker swatches of the admin. Do not edit. */\n${swatches}\n`);
    if (failures.length) {
        console.error('Contrast too low:\n' + failures.join('\n'));
        process.exit(1);
    }
    console.log(`${SITE_COLORS.length} colours × ${VARIANTS.length} variants written, all pairs pass WCAG AA.`);
}
