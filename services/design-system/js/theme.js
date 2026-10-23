import { argbFromHex, hexFromArgb, Hct, SchemeFidelity, MaterialDynamicColors } from './libs/material-color-utilities.js';

/**
 * Material 3 colour scheme from a single seed colour (the practice's brand colour).
 * Every colour role is written as a CSS custom property (--md-sys-color-*), so all
 * components follow the practice colour with correct contrast. Light scheme only.
 */

export const DEFAULT_SEED = '#1a73e8';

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

const HEX = /^#([0-9a-f]{3}|[0-9a-f]{6})$/i;

let appliedSeed = null;

function cssName(role) {
    return '--md-sys-color-' + role.replace(/[A-Z]/g, (c) => '-' + c.toLowerCase());
}

/** All colour roles for the seed as { '--md-sys-color-primary': '#...' }. Invalid seeds fall back to the default. */
export function themeColors(seed) {
    const source = HEX.test(seed ?? '') ? seed : DEFAULT_SEED;
    const scheme = new SchemeFidelity(Hct.fromInt(argbFromHex(source)), false, 0);
    const colors = {};
    for (const role of ROLES) {
        colors[cssName(role)] = hexFromArgb(MaterialDynamicColors[role].getArgb(scheme));
    }
    return colors;
}

/** Applies the scheme of the seed colour to the whole page (no-op if it is already active). */
export function applyTheme(seed, target = document.documentElement) {
    const source = HEX.test(seed ?? '') ? seed.toLowerCase() : DEFAULT_SEED;
    if (source === appliedSeed && target === document.documentElement) {
        return;
    }
    const colors = themeColors(source);
    for (const [name, value] of Object.entries(colors)) {
        target.style.setProperty(name, value);
    }
    if (target === document.documentElement) {
        appliedSeed = source;
        document.querySelector('meta[name="theme-color"]')?.setAttribute('content', colors['--md-sys-color-primary']);
    }
}
