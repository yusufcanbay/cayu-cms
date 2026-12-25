import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * The website on paper and in the contrast mode of Windows (forced colours): on paper browsers leave out backgrounds, so light text would be pale on
 * white, and closed answers would be missing; in the contrast mode a surface is only seen by its border. The real styles, the markup as themes/basis
 * writes it.
 */

const read = path => readFileSync(new URL(`../../services/${path}`, import.meta.url), 'utf8');
const THEMES = JSON.parse(read('themes/index.json')).filter(theme => theme !== 'basis');
const BASE = ['design-system/css/tokens.css', 'design-system/css/colors/blue.css', 'themes/basis/theme.css'].map(read).join('');
const PHOTO = 'data:image/svg+xml,<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="600"/>';
const SAMPLE = `
    <header class="cayu-header"><div class="cayu-contact-bar"><ul class="cayu-contact-bar__list"><li>Telefon: <a href="#">030 123</a></li></ul></div>
        <a class="cayu-header__brand" href="#"><span class="cayu-header__name">Praxis</span></a>
        <nav class="cayu-nav"><a class="cayu-nav__link" href="#">Menü</a></nav><div class="cayu-header__tools"><a class="cayu-search-link" href="#">Suche</a></div></header>
    <main class="cayu-main">
        <section class="cayu-hero cayu-hero--cover"><picture><img class="cayu-hero__backdrop" src='${PHOTO}' alt=""></picture>
            <div class="cayu-hero__inner"><h1 class="cayu-hero__heading">Willkommen</h1><a class="cayu-button cayu-button--primary" href="#">Termin</a></div></section>
        <section class="cayu-bg-primary"><p>Kachel</p><div class="cayu-card"><p>Karte</p></div></section>
        <details class="cayu-faq__item"><summary class="cayu-faq__question">Frage</summary><div class="cayu-faq__answer"><p>Antwort</p></div></details>
        <div class="cayu-video"><details class="cayu-video__transcript"><summary>Mitschrift</summary><p>Gesprochenes</p></details></div></main>
    ${['', 'cayu-footer--dark', 'cayu-footer--black'].map(tone => `<footer class="cayu-footer ${tone}"><p>Ort</p><a class="cayu-footer__link" href="#">Impressum</a></footer>`).join('')}`;
// WCAG 1.4.3 for text, here on white paper
const TEXT_MINIMUM = 4.5;

const open = (page, theme) => page.setContent(`<!doctype html><html lang="de"><head><title>${theme}</title><style>${BASE}${read(`themes/${theme}/theme.css`)}</style></head>
    <body class="cayu-body cayu-nav-side cayu-header-sticky">${SAMPLE}</body></html>`);

/** Runs in the page: the texts too pale on white. */
function tooPale(minimum) {
    const canvas = Object.assign(document.createElement('canvas'), { width: 1, height: 1 }).getContext('2d', { willReadFrequently: true });
    const onPaper = (color) => {
        canvas.fillStyle = color;
        canvas.fillRect(0, 0, 1, 1);
        const [red, green, blue] = [...canvas.getImageData(0, 0, 1, 1).data].map(value => value / 255)
            .map(value => value <= 0.03928 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4);
        return 1.05 / (0.2126 * red + 0.7152 * green + 0.0722 * blue + 0.05);
    };
    return [...document.querySelectorAll('a, p, h1, li, summary')].filter(element => element.checkVisibility() && onPaper(getComputedStyle(element).color) < minimum)
        .map(element => element.textContent.trim());
}

for (const theme of THEMES) {
    test(`onPaperEverythingCanBeReadAndNothingIsMissing: ${theme}`, async ({ page }) => {
        await page.emulateMedia({ media: 'print' });
        await open(page, theme);
        expect(await page.evaluate(tooPale, TEXT_MINIMUM)).toEqual([]);
        // answers and transcripts that are closed on the screen
        for (const text of ['Antwort', 'Gesprochenes']) {
            expect(await page.getByText(text, { exact: true }).evaluate(element => element.checkVisibility({ contentVisibilityAuto: true })), text).toBe(true);
        }
        // nothing to click on paper, no large empty area in the place of the photo
        for (const useless of ['.cayu-nav', '.cayu-header__tools', '.cayu-hero__backdrop']) {
            await expect(page.locator(useless)).toBeHidden();
        }
        const heights = await page.locator('.cayu-hero__inner, .cayu-hero').evaluateAll(boxes => boxes.map(box => box.getBoundingClientRect().height));
        expect(heights[0] / heights[1]).toBeLessThan(2);
    });
}

test.describe('contrast mode of Windows', () => {
    test.use({ forcedColors: 'active' });

    for (const theme of THEMES) {
        test(`surfacesHaveABorder: ${theme}`, async ({ page }) => {
            await open(page, theme);
            for (const surface of ['.cayu-button', '.cayu-card', '.cayu-faq__item']) {
                await expect(page.locator(surface).first(), surface).toHaveCSS('border-left-style', 'solid');
            }
        });
    }
});
