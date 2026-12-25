import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * What a style changes for headings and images goes for all of them: a style with a font of its own for headings uses it for every heading, also those
 * in texts, forms, events and the footer; an image over the whole width has neither corners nor a frame. The real styles, the markup as
 * themes/basis writes it.
 */

const read = path => readFileSync(new URL(`../../services/${path}`, import.meta.url), 'utf8');
const THEMES = JSON.parse(read('themes/index.json')).filter(theme => theme !== 'basis');
const BASE = ['design-system/css/tokens.css', 'design-system/css/colors/blue.css', 'themes/basis/theme.css'].map(read).join('');
const SAMPLE = `
    <main class="cayu-main"><h1 class="cayu-page-title">Seite</h1><h2 class="cayu-heading" id="heading">Baustein</h2>
        <h1 class="cayu-hero__heading">Hero</h1><h2 class="cayu-cta__heading">Aufruf</h2><h3 class="cayu-card__title">Karte</h3>
        <h3 class="cayu-team__name">Person</h3><h3 class="cayu-post__title">Beitrag</h3>
        <h2 class="cayu-heading cayu-text-image__heading">Text mit Bild</h2>
        <div class="cayu-text"><p>Text</p><h2>Im Text groß</h2><h3>Im Text klein</h3></div>
        <h3 class="cayu-form__step-title">Schritt</h3><p class="cayu-events__title" data-heading>Termin</p>
        <p class="cayu-qr__title" data-heading>QR-Code</p>
        <table class="cayu-month"><caption data-heading>Januar</caption></table>
        <figure class="cayu-image cayu-image--full"><picture><img alt="" width="10" height="10"></picture></figure></main>
    <footer class="cayu-footer cayu-footer--columns"><h2 class="cayu-footer__heading">Öffnungszeiten</h2></footer>`;

/** The fonts of all headings by their text. */
const fonts = page => page.locator('h1, h2, h3, [data-heading]')
    .evaluateAll(headings => Object.fromEntries(headings.map(heading => [heading.textContent, getComputedStyle(heading).fontFamily])));

async function open(page, css) {
    await page.setContent(`<!doctype html><html lang="de"><head><title>Stil</title><style>${css}</style></head><body class="cayu-body">${SAMPLE}</body></html>`);
}

for (const theme of THEMES) {
    test(`everyHeadingHasTheFontOfTheStyle: ${theme}`, async ({ page }) => {
        await open(page, BASE);
        const without = await fonts(page);
        await open(page, BASE + read(`themes/${theme}/theme.css`));
        const own = await fonts(page);
        const expected = own.Baustein === without.Baustein ? without : Object.fromEntries(Object.keys(own).map(heading => [heading, own.Baustein]));
        expect(own).toEqual(expected);
    });

    test(`anImageOverTheWholeWidthReachesTheEdgesWithoutCornersAndFrame: ${theme}`, async ({ page }) => {
        await open(page, BASE + read(`themes/${theme}/theme.css`));
        const image = page.locator('.cayu-image--full img');
        await expect(image).toHaveCSS('border-radius', '0px');
        await expect(image).toHaveCSS('border-top-width', '0px');
        await expect(image).toHaveCSS('padding', '0px');
        // the page, not the window: "klassisch" is a sheet narrower than the window
        const [width, room] = await image.evaluate(element => [element, element.closest('main')].map(box => box.getBoundingClientRect().width));
        expect(width).toBe(room);
    });
}
