import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * Every style with every palette, on every background and in high contrast: can the texts be read, and can the focus ring be seen where the
 * keyboard is? Measured on what the browser really paints — the palette script only knows the pairs, not which of two CSS rules wins in a style.
 * The stylesheets come straight from services/, the markup is a sample with the classes of themes/basis (layout, footer, hero): 9 styles × 51
 * palettes as published websites would take hours.
 */

const SERVICES = new URL('../../services/', import.meta.url);
const read = path => readFileSync(new URL(path, SERVICES), 'utf8');
const json = path => JSON.parse(read(path));

const THEMES = json('themes/index.json').filter(theme => theme !== 'basis');
const COLORS = json('design-system/css/colors/index.json');
// the files of a colour: calm, vivid, brand (services/design-system/js/sitePalette.js, VARIANTS)
const VARIANT_SUFFIXES = ['', '-vivid', '-brand'];
const BACKGROUNDS = ['', 'cayu-surface-white', 'cayu-surface-colored'];
// the colours of the header, each once per palette: none of them follows the background. The scheme "brand" has a main colour of its own there
const HEADER = json('design-system/design-choices.json').headerTone;
// and the see-through one over a photo (headerOnPhoto), which has none of them
const ON_PHOTO = 'cayu-header-on-photo';
const headerTones = palette => [...HEADER.values.slice(1).map(tone => HEADER.class + tone), ON_PHOTO]
    .map(name => (name === `${HEADER.class}primary` && palette.endsWith('-brand') ? `${name} ${HEADER.class}brand` : name));
// WCAG 2.2: 1.4.3 text (AA), 1.4.11 what is not text, so the focus ring
const TEXT_MINIMUM = 4.5;
const RING_MINIMUM = 3;

const footer = tone => `
    <footer class="cayu-footer ${tone}"><p>Text</p><a class="cayu-footer__link" href="#">Impressum</a><a class="cayu-button" href="#">Kontakt</a></footer>`;
// a coloured tile with a light card on it, and the window its QR button opens
const tile = (color, button) => `
    <section class="cayu-bg-${color}"><p>Text <a href="#">Link</a></p><a class="cayu-button cayu-button--${button}" href="#">Knopf</a>
        <button class="cayu-button cayu-button--secondary" type="button">QR-Code</button>
        <div class="cayu-card"><p>Auf der Karte <a href="#">Link auf der Karte</a></p></div>
        <dialog class="cayu-zoom" open><button class="cayu-zoom__close" type="button">Schließen</button></dialog></section>`;
const SAMPLE = `
    <header class="cayu-header">
        <div class="cayu-contact-bar"><ul class="cayu-container cayu-contact-bar__list"><li>Telefon: <a href="#">030 123</a></li></ul></div>
        <a class="cayu-header__brand" href="#"><span class="cayu-header__name">Name</span></a>
        <a class="cayu-nav__link" href="#">Seite</a>
        <a class="cayu-nav__link" href="#" aria-current="page">Diese Seite</a>
        <a class="cayu-nav__link cayu-nav__link--section" href="#">Bereich</a>
        <nav class="cayu-nav"><ul class="cayu-nav__list"><li><a class="cayu-nav__link cayu-nav__link--button" href="#">Als Knopf</a></li></ul>
            <ul class="cayu-nav__mobile-list"><li><a class="cayu-nav__link cayu-nav__link--button" href="#">Als Knopf im Menü</a></li>
                <li><a class="cayu-nav__link" href="#" aria-current="page">Diese Seite im Menü</a></li></ul></nav>
        <a class="cayu-search-link" href="#">Suche</a>
        <a class="cayu-search-link" href="#" aria-current="page">Suche offen</a>
        <a class="cayu-easy-link" href="#">Leichte Sprache</a>
        <button class="cayu-nav__toggle" type="button">Menü</button>
        <button class="cayu-languages__toggle" type="button">Deutsch</button>
        <ul class="cayu-languages__list"><li><a class="cayu-languages__link" href="#">English</a></li>
            <li><a class="cayu-languages__link" href="#" aria-current="true">Deutsch</a></li></ul>
        <ul class="cayu-nav__mobile-list"><li><a class="cayu-nav__link" href="#">Menü offen</a></li></ul>
        <ul class="cayu-nav__mobile-list cayu-panel__list"><li class="cayu-panel__item"><a class="cayu-panel__link" href="#">Leiste</a></li></ul>
    </header>
    <main class="cayu-main">
        <p>Text <a href="#">Link</a></p>
        <a class="cayu-button cayu-button--primary" href="#">Knopf</a>
        <a class="cayu-button cayu-button--secondary" href="#">Knopf</a>
        <a class="cayu-button cayu-button--tertiary" href="#">Knopf</a>
        ${tile('primary', 'inverse')}${tile('accent', 'primary')}
        <div class="cayu-card"><p>Auf der Karte <a href="#">Link auf der Karte</a></p></div>
        <section class="cayu-hero cayu-hero--cover"><p>Text</p><a href="#">Link</a>
            <a class="cayu-button cayu-button--primary" href="#">Knopf</a></section>
    </main>
    ${['', 'cayu-footer--dark', 'cayu-footer--black'].map(footer).join('')}`;

/** Runs in the page: what is too weak right now, as readable lines. */
function tooWeak({ onPhotoClass, within, textMinimum, ringMinimum }) {
    const canvas = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }).getContext('2d', { willReadFrequently: true });
    // painted over white: under the dark veil of a large hero a white photo is the worst case for light text
    const painted = (colors) => {
        canvas.fillStyle = '#ffffff';
        canvas.fillRect(0, 0, 1, 1);
        for (const color of colors) {
            canvas.fillStyle = color;
            canvas.fillRect(0, 0, 1, 1);
        }
        return [...canvas.getImageData(0, 0, 1, 1).data].slice(0, 3);
    };
    const luminance = (rgb) => {
        const [red, green, blue] = rgb.map(value => value / 255).map(value => value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4);
        return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
    };
    const contrast = (one, other) => {
        const [light, dark] = [luminance(one), luminance(other)].sort((first, second) => second - first);
        return (light + 0.05) / (dark + 0.05);
    };
    const veil = hero => getComputedStyle(hero, '::before').backgroundColor;
    // design headerOnPhoto: the hero's photo and veil lie over the surface of the header — of its own only what stands above them has a background
    const onPhoto = document.body.classList.contains(onPhotoClass);
    // every background from the page up to the element
    const layers = (element) => {
        const found = [];
        for (let at = element; at; at = at.parentElement) {
            if (onPhoto && at.classList.contains('cayu-header')) {
                return [veil(document.querySelector('.cayu-hero--cover')), ...found];
            }
            found.unshift(getComputedStyle(at).backgroundColor);
            if (at.classList.contains('cayu-hero--cover')) {
                // the veil over the photo, which itself is the white below
                return [veil(at), ...found.slice(1)];
            }
        }
        return found;
    };
    const place = (element) => {
        const area = element.closest('.cayu-contact-bar, header, .cayu-hero, .cayu-bg-primary, .cayu-bg-accent, main, footer');
        return `${area.className} → ${element.className || element.localName}${element.ariaCurrent ? ' (aktuell)' : ''} „${element.textContent.trim()}“`;
    };
    const weak = [];
    const compare = (what, element, front, back, minimum) => {
        const ratio = contrast(painted([...back, front]), painted(back));
        if (ratio < minimum) {
            weak.push({ line: `${what}: ${place(element)}`, ratio: Math.round(ratio * 100) / 100 });
        }
    };
    const all = selector => document.querySelector(within).querySelectorAll(selector);
    for (const element of all('a, p, button, .cayu-contact-bar li')) {
        compare('Text', element, getComputedStyle(element).color, layers(element), textMinimum);
    }
    for (const element of all('a, button')) {
        element.focus();
        const style = getComputedStyle(element);
        // a ring with a negative offset lies inside the element, else around it
        const around = parseFloat(style.outlineOffset) < 0 ? element : element.parentElement;
        compare('Fokusring', element, style.outlineStyle === 'none' ? 'transparent' : style.outlineColor, layers(around), ringMinimum);
    }
    return weak;
}

for (const theme of THEMES) {
    test(`textsAndFocusRingsCanBeSeenInEveryPalette: ${theme}`, async ({ page }) => {
        await page.setContent(`<!doctype html><html lang="de"><head><title>${theme}</title></head><body class="cayu-body">${SAMPLE}</body></html>`);
        await page.addStyleTag({ content: read('design-system/css/tokens.css') });
        await page.evaluate(() => document.head.append(Object.assign(document.createElement('style'), { id: 'palette' })));
        await page.addStyleTag({ content: read('themes/basis/theme.css') + read(`themes/${theme}/theme.css`) });
        // colours that glide would be measured half way; keyboard, so the browser shows its focus
        await page.addStyleTag({ content: '* { transition: none !important; animation: none !important; }' });
        await page.keyboard.press('Tab');
        const worst = new Map();
        for (const contrast of ['no-preference', 'more']) {
            await page.emulateMedia({ contrast });
            for (const palette of COLORS.flatMap(color => VARIANT_SUFFIXES.map(suffix => color + suffix))) {
                await page.evaluate(css => document.getElementById('palette').textContent = css, read(`design-system/css/colors/${palette}.css`));
                const looks = [...BACKGROUNDS.map(name => ({ name, within: 'body' })), ...headerTones(palette).map(name => ({ name, within: 'header' }))];
                for (const { name: look, within } of looks) {
                    await page.evaluate(name => document.body.className = `cayu-body ${name}`, look);
                    for (const { line, ratio } of await page.evaluate(tooWeak, { onPhotoClass: ON_PHOTO, within, textMinimum: TEXT_MINIMUM, ringMinimum: RING_MINIMUM })) {
                        if (ratio < (worst.get(line)?.ratio ?? Infinity)) {
                            worst.set(line, { ratio, where: `${palette} ${look} ${contrast}` });
                        }
                    }
                }
            }
        }
        expect([...worst].map(([line, { ratio, where }]) => `${line} — ${ratio}:1 (${where})`)).toEqual([]);
    });
}
