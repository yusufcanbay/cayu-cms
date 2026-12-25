import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * The header that stays at the top (design: stickyHeader) covers neither the place a link jumps to nor the image that stays beside a long text —
 * in every arrangement of the menu, also with logo, contact bar and a menu in two rows. The real styles, the markup as themes/basis writes it.
 */

const read = path => readFileSync(new URL(`../../services/${path}`, import.meta.url), 'utf8');
const STYLES = ['design-system/css/tokens.css', 'design-system/css/colors/blue.css', 'themes/basis/theme.css'].map(read).join('');
const CONTACT_BAR = `<div class="cayu-contact-bar"><ul class="cayu-container cayu-contact-bar__list"><li>Telefon: <a href="#">030 123</a></li></ul></div>`;
// so many entries that the menu needs a second row at the usual width of a computer
const TWO_ROWS = 14;
const ONE_ROW = 5;
// how far the page is scrolled while the image stays: the text beside it is much longer
const INTO_THE_TEXT = 800;

const site = ({ nav, entries, contactBar }) => `<!doctype html><html lang="de"><head><title>Kopf</title><style>${STYLES}</style></head>
    <body class="cayu-body cayu-nav-${nav} cayu-header-sticky"><header class="cayu-header">${contactBar ? CONTACT_BAR : ''}
        <div class="cayu-container cayu-header__inner">
            <a class="cayu-header__brand" href="#"><img class="cayu-header__logo" width="100" height="100" alt=""><span class="cayu-header__name">Praxis</span></a>
            <nav class="cayu-nav"><ul class="cayu-nav__list">${'<li class="cayu-nav__item"><a class="cayu-nav__link" href="#">Menüpunkt</a></li>'.repeat(entries)}</ul></nav>
            <div class="cayu-header__tools"><a class="cayu-search-link" href="#">Suche</a></div></div></header>
    <main class="cayu-main"><a href="#ziel" id="sprung">Zum Ziel</a>
        <div class="cayu-container cayu-text-image cayu-text-image--side"><picture><div class="cayu-text-image__image" id="bild">Bild</div></picture>
            <div class="cayu-text cayu-text-image__body"><div style="height: 3000px">Langer Text</div></div></div>
        <h2 id="ziel">Ziel</h2><div style="height: 3000px"></div></main></body></html>`;

for (const nav of ['top', 'centered', 'hamburger', 'panel']) {
    for (const entries of [ONE_ROW, TWO_ROWS]) {
        for (const contactBar of [false, true]) {
            test(`nothingIsHiddenBehindTheHeader: ${nav}, ${entries} entries${contactBar ? ', contact bar' : ''}`, async ({ page }) => {
                await page.setContent(site({ nav, entries, contactBar }));
                const top = selector => page.locator(selector).evaluate(element => element.getBoundingClientRect().top);
                const headerEnd = () => page.locator('header').evaluate(element => element.getBoundingClientRect().bottom);

                await page.locator('#bild').evaluate((image, by) => scrollTo(0, image.getBoundingClientRect().top + by), INTO_THE_TEXT);
                expect(await top('header')).toBe(0);
                expect(await top('#bild')).toBeGreaterThanOrEqual(await headerEnd());

                await page.evaluate(() => document.getElementById('ziel').scrollIntoView());
                expect(await top('#ziel')).toBeGreaterThanOrEqual(await headerEnd());
            });
        }
    }
}
