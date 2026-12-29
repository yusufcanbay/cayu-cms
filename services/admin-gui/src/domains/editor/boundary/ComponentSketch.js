import { html, svg } from '../../../libs/lit-html.js';

/*
 * Drawn sketches of the components for the insert dialog — a picture says more than the hint below the name. Only
 * shapes: "strong" = main colour, "soft" = its container colour, "line" = a line of text, "on" = on the main colour,
 * "frame" = an outline. Colours from tokens (style.css), the drawing itself is decoration (aria-hidden).
 */

const line = (left, top, width, height = 4) => svg`<rect class="cayu-sketch__line" x="${left}" y="${top}" width="${width}" height="${height}" rx="${height / 2}"/>`;
const strong = (left, top, width, height, radius = 2) => svg`<rect class="cayu-sketch__strong" x="${left}" y="${top}" width="${width}" height="${height}" rx="${radius}"/>`;
const soft = (left, top, width, height, radius = 3) => svg`<rect class="cayu-sketch__soft" x="${left}" y="${top}" width="${width}" height="${height}" rx="${radius}"/>`;
const on = (left, top, width, height = 4) => svg`<rect class="cayu-sketch__on" x="${left}" y="${top}" width="${width}" height="${height}" rx="${height / 2}"/>`;
const frame = (left, top, width, height, radius = 2) => svg`<rect class="cayu-sketch__frame" x="${left}" y="${top}" width="${width}" height="${height}" rx="${radius}"/>`;
const circle = (kind, cx, cy, radius) => svg`<circle class="cayu-sketch__${kind}" cx="${cx}" cy="${cy}" r="${radius}"/>`;

/** A picture: a sun and mountains on the container colour. */
function picture(left, top, width, height) {
    const base = top + height;
    const points = `${left + width * 0.08},${base - 4} ${left + width * 0.4},${top + height * 0.45} ${left + width * 0.58},${top + height * 0.7} `
        + `${left + width * 0.72},${top + height * 0.55} ${left + width * 0.92},${base - 4}`;
    return svg`${soft(left, top, width, height)}${circle('strong', left + width * 0.25, top + height * 0.3, Math.min(width, height) * 0.1)}
        <polygon class="cayu-sketch__strong" points="${points}"/>`;
}

/** A five-pointed star around cx/cy. */
function star(cx, cy, outer) {
    const points = [];
    for (let index = 0; index < 10; index++) {
        const radius = index % 2 === 0 ? outer : outer * 0.45;
        const angle = Math.PI / 5 * index - Math.PI / 2;
        points.push(`${(cx + radius * Math.cos(angle)).toFixed(1)},${(cy + radius * Math.sin(angle)).toFixed(1)}`);
    }
    return svg`<polygon class="cayu-sketch__strong" points="${points.join(' ')}"/>`;
}

/** The sketch of every block of a program next to CaYu: a box with a picture and text — CaYu cannot know how it looks. */
export const EXTENSION_SKETCH = 'extension';

const SKETCHES = {
    [EXTENSION_SKETCH]: () => svg`${frame(8, 8, 104, 56, 4)}${picture(16, 16, 36, 40)}${strong(60, 18, 40, 6)}${line(60, 32, 44)}${line(60, 42, 36)}`,
    heading: () => svg`${strong(10, 20, 72, 10, 3)}${line(10, 40, 100)}${line(10, 50, 86)}`,
    text: () => svg`${line(10, 10, 100)}${line(10, 20, 94)}${line(10, 30, 100)}${line(10, 40, 70)}
        ${circle('strong', 13, 54, 2.5)}${line(20, 52, 60)}${circle('strong', 13, 63, 2.5)}${line(20, 61, 48)}`,
    image: () => svg`${picture(14, 6, 92, 50)}${line(34, 62, 52, 3)}`,
    'text-image': () => svg`${picture(8, 10, 48, 52)}${strong(64, 14, 40, 6)}${line(64, 28, 48)}${line(64, 37, 44)}
        ${line(64, 46, 48)}${line(64, 55, 30)}`,
    cards: () => svg`${[8, 46, 84].map(left => svg`${soft(left, 8, 28, 56)}${circle('strong', left + 14, 22, 6)}
        ${line(left + 5, 36, 18)}${line(left + 4, 45, 20, 3)}${line(left + 6, 52, 16, 3)}`)}`,
    button: () => svg`${line(20, 12, 80)}${strong(32, 28, 56, 18, 9)}${on(46, 35, 28)}`,
    hero: () => svg`${strong(4, 4, 112, 64, 4)}${on(16, 20, 70, 8)}${on(16, 34, 52)}
        <rect class="cayu-sketch__soft" x="16" y="46" width="32" height="12" rx="6"/>`,
    'opening-hours': () => svg`${[10, 22, 34, 46, 58].map((top, row) => svg`${line(10, top, 26)}${row === 4 ? line(70, top, 24) : line(70, top, 40)}`)}`,
    pinboard: () => svg`${[8, 44, 80].map(left => svg`${soft(left, 14, 32, 44)}${circle('strong', left + 16, 14, 3)}${line(left + 5, 26, 22, 3)}${line(left + 5, 34, 18, 3)}${line(left + 5, 42, 20, 3)}`)}`,
    events: () => svg`${[8, 30, 52].map(top => svg`${soft(8, top, 20, 16)}${line(34, top + 2, 50, 3)}${line(34, top + 9, 70)}`)}`,
    'contact-box': () => svg`${soft(8, 8, 104, 56)}${[22, 36, 50].map(top => svg`${circle('strong', 22, top + 2, 4)}${line(32, top, 58)}`)}`,
    donation: () => svg`${line(8, 14, 34, 3)}${line(8, 22, 50)}${line(8, 36, 24, 3)}${line(8, 44, 56)}${frame(76, 16, 36, 36, 3)}
        ${strong(81, 21, 9, 9, 1)}${strong(98, 21, 9, 9, 1)}${strong(81, 38, 9, 9, 1)}${strong(99, 39, 7, 7, 1)}`,
    'call-to-action': () => svg`${strong(8, 12, 104, 48, 6)}${on(18, 22, 62, 7)}${on(18, 34, 46)}
        <rect class="cayu-sketch__soft" x="18" y="44" width="34" height="10" rx="5"/>`,
    form: () => svg`${line(10, 6, 30, 3)}${frame(10, 12, 100, 11)}${line(10, 29, 30, 3)}${frame(10, 35, 100, 11)}
        ${strong(10, 54, 34, 12, 6)}`,
    team: () => svg`${[24, 60, 96].map(cx => svg`${circle('soft', cx, 24, 14)}${circle('strong', cx, 20, 5)}
        <path class="cayu-sketch__strong" d="M${cx - 9} 34 a9 7 0 0 1 18 0 z"/>${line(cx - 12, 46, 24)}${line(cx - 9, 55, 18, 3)}`)}`,
    faq: () => svg`${[6, 22, 38, 54].map((top, row) => svg`${frame(8, top, 104, 13, 3)}${line(15, top + 4.5, row === 0 ? 62 : 50)}
        <path class="cayu-sketch__chevron" d="M97 ${top + 5} l4 4 l4 -4"/>`)}`,
    quote: () => svg`${[44, 52, 60, 68, 76].map(cx => star(cx, 12, 4.5))}${line(14, 26, 92)}${line(20, 35, 80)}
        ${line(28, 44, 64)}${line(42, 58, 36, 3)}`,
    logos: () => svg`${[8, 46, 84].map((left, index) => svg`${frame(left, 22, 28, 28, 3)}${index === 1 ? circle('strong', left + 14, 36, 8)
        : strong(left + 5, 32, 18, 8)}`)}`,
    gallery: () => svg`${[8, 46, 84].map(left => svg`${picture(left, 8, 28, 26)}${picture(left, 40, 28, 26)}`)}`,
    divider: () => svg`${line(10, 10, 100)}${line(10, 19, 80)}${strong(10, 34, 100, 3, 1.5)}${line(10, 48, 100)}${line(10, 57, 66)}`,
    'latest-posts': () => svg`${[8, 46, 84].map(left => svg`${picture(left, 6, 28, 22)}<rect class="cayu-sketch__strong" x="${left}" y="33" width="14" height="3" rx="1.5"/>
        ${line(left, 41, 28)}${line(left, 50, 24, 3)}${line(left, 57, 20, 3)}`)}`,
    video: () => svg`${soft(10, 6, 100, 60)}${circle('strong', 60, 33, 13)}<polygon class="cayu-sketch__on" points="55,26 55,40 67,33"/>
        ${line(18, 58, 84, 3)}`,
    map: () => svg`${soft(8, 6, 104, 60)}<path class="cayu-sketch__road" d="M8 46 C 40 40, 60 54, 112 30 M 34 6 L 46 66"/>
        <path class="cayu-sketch__strong" d="M72 16 a9 9 0 0 1 9 9 c0 7 -9 17 -9 17 s-9 -10 -9 -17 a9 9 0 0 1 9 -9 z"/>
        ${circle('on', 72, 25, 3.5)}`,
};

/** Sketch of a component type; a type without a sketch gets an empty frame. */
export function componentSketch(type) {
    const draw = SKETCHES[type];
    return html`<svg class="cayu-sketch ${draw ? '' : 'cayu-sketch--none'}" viewBox="0 0 120 72" aria-hidden="true" focusable="false">${draw ? draw() : frame(8, 8, 104, 56)}</svg>`;
}
