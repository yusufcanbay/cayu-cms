import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { contrast } from '../../../design-system/js/sitePalette.js';

/*
 * The admin's buttons lay their text colour over the container on hover, focus and press (components.css:
 * color-mix(content x%, container)). The container gets closer to the text — the text must still reach WCAG 2.2 AA
 * 1.4.3 in every state, not only at rest (the palette check sees only the resting pair).
 */
const TOKENS = readFileSync(new URL('../../../design-system/css/tokens.css', import.meta.url), 'utf8');

// WCAG 2.2 AA 1.4.3: normal text needs 4.5:1
const TEXT_MINIMUM = 4.5;
const HEX_CHANNELS = [1, 3, 5];
const HEX_CHANNEL_LENGTH = 2;
const HEX = 16;
const PERCENT = 100;

function token(name) {
    const declaration = TOKENS.split('\n').find(line => line.trim().startsWith(`--${name}:`));
    return declaration.split(':')[1].split(';')[0].trim();
}

/** color-mix(in srgb, top share, bottom): each sRGB channel blended by the share. */
function mixed(top, share, bottom) {
    return '#' + HEX_CHANNELS.map((offset) => {
        const channel = hex => parseInt(hex.slice(offset, offset + HEX_CHANNEL_LENGTH), HEX);
        const blended = Math.round(channel(top) * share + channel(bottom) * (1 - share));
        return blended.toString(HEX).padStart(HEX_CHANNEL_LENGTH, '0');
    }).join('');
}

const BUTTONS = [
    { name: 'filled', content: 'md-sys-color-on-primary', container: 'md-sys-color-primary' },
    { name: 'tonal', content: 'md-sys-color-on-secondary-container', container: 'md-sys-color-secondary-container' },
];
const STATES = ['hover', 'focus', 'pressed'];
const capital = word => word[0].toUpperCase() + word.slice(1);

describe('buttonStateContrast', () => {
    for (const { name, content, container } of BUTTONS) {
        for (const state of STATES) {
            it(`keepsTheTextOf${capital(name)}ButtonsReadableOn${capital(state)}`, () => {
                const share = parseFloat(token(`md-sys-state-${state}-opacity`)) / PERCENT;
                const text = token(content);
                const background = mixed(text, share, token(container));
                expect(contrast(text, background)).toBeGreaterThanOrEqual(TEXT_MINIMUM);
            });
        }
    }
});
