/*
 * The generated website: only own resources, no JavaScript, strict headers, languages and easy language.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';
import { SITE } from '../support/test-site.js';

const PAGES = [SITE.home, SITE.homeEnglish, SITE.homeEasy, SITE.services, SITE.contact, SITE.imprint, SITE.privacy, SITE.blog, SITE.post];

test('websiteLoadsNothingFromOtherServersAndNoJavaScript', async ({ page, baseURL }) => {
    const origin = new URL(baseURL).origin;
    const foreign = [];
    const scripts = [];
    page.on('request', (request) => {
        if (new URL(request.url()).origin !== origin) {
            foreign.push(request.url());
        }
        if (request.resourceType() === 'script') {
            scripts.push(request.url());
        }
    });
    for (const path of PAGES) {
        const response = await page.goto(path);
        expect(response.status(), path).toBe(200);
        await expect(page.locator('h1')).toHaveCount(1);
    }
    expect(foreign).toEqual([]);
    expect(scripts).toEqual([]);
});

test('strictSecurityHeaders', async ({ request }) => {
    // a page of the website, and an address it does not have — the 404 page is answered by a route of its own in Caddy
    for (const [path, status] of [['/404.html', 200], ['/gibt-es-nicht-e2e/', 404]]) {
        const response = await request.get(path);
        expect(response.status(), path).toBe(status);
        const headers = response.headers();
        expect(headers['content-security-policy'], path).toContain("default-src 'self'");
        expect(headers['content-security-policy'], path).toContain("frame-ancestors 'none'");
        expect(headers['x-content-type-options'], path).toBe('nosniff');
        expect(headers['x-frame-options'], path).toBe('DENY');
        expect(headers['referrer-policy'], path).toBe('strict-origin-when-cross-origin');
        expect(headers['server'], path).toBeUndefined();
    }
});

test('pagesAreCheckedForChangesOnEveryVisitAssetsKeptForAWeek', async ({ request }) => {
    // a changed page (opening hours, design) must show at once, not after the browser's own guess
    for (const path of [SITE.home, SITE.contact, SITE.blog, '/search/']) {
        expect((await request.get(path)).headers()['cache-control'], path).toBe('no-cache');
    }
    // stylesheets come under a new address (?v=) when they change — they may stay a week
    expect((await request.get('/assets/theme.css')).headers()['cache-control']).toBe('public, max-age=604800');
});

test('adminIsCheckedForUpdatesOnEveryLoad', async ({ request }) => {
    // the admin files keep their names across versions — a cached copy would hide an update for a day
    for (const path of ['/admin/', '/admin/app.js', '/admin/css/style.css']) {
        expect((await request.get(path)).headers()['cache-control']).toBe('no-cache');
    }
});

test('menusAreListsWithoutBullets', async ({ page }) => {
    // guards the theme's CSS: a broken rule shows up here first (menus, languages, footer)
    await page.goto('/');
    for (const list of ['.cayu-nav__list', '.cayu-languages__list', '.cayu-footer__list']) {
        expect(await page.locator(list).first().evaluate(el => getComputedStyle(el).listStyleType), list).toBe('none');
    }
});

test('unknownAddressShowsOwnNotFoundPage', async ({ page }) => {
    const response = await page.goto('/gibt-es-nicht/');
    expect(response.status()).toBe(404);
    await expect(page.getByRole('heading', { level: 1, name: 'Seite nicht gefunden' })).toBeVisible();
});

test('languageSwitchAndEasyLanguageLeadToTheSamePage', async ({ page }) => {
    await page.goto('/');
    const languages = page.getByRole('navigation', { name: 'Sprache' });
    await languages.getByText('Sprache: Deutsch').filter({ visible: true }).click();
    await languages.getByRole('link', { name: 'English' }).click();
    await expect(page).toHaveURL(/\/en\/$/);
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');

    await page.goto('/');
    await page.getByRole('link', { name: 'Leichte Sprache' }).click();
    await expect(page).toHaveURL(/\/leichte-sprache\/$/);
    await page.getByRole('link', { name: 'Alltags-Sprache', exact: true }).click();
    await expect(page).toHaveURL(/\/$/);
});

test('languagesAreAMenuThatOpensWithoutJavaScript', async ({ browser, baseURL }) => {
    for (const viewport of [{ width: 1280, height: 800 }, { width: 390, height: 844 }]) {
        const context = await browser.newContext({ javaScriptEnabled: false, viewport, baseURL });
        const page = await context.newPage();
        await page.goto('/');
        const languages = page.getByRole('navigation', { name: 'Sprache' });
        const english = languages.getByRole('link', { name: 'English' });
        // closed at first: one button with the current language instead of a row of links
        await expect(english).toBeHidden();
        const toggle = languages.locator('summary, button').filter({ visible: true });
        await expect(toggle).toHaveText('Sprache: Deutsch');
        // keyboard: Tab to it, Enter opens; the current language is marked
        await toggle.focus();
        await page.keyboard.press('Enter');
        await expect(english).toBeVisible();
        await expect(languages.getByRole('link', { name: 'Deutsch' })).toHaveAttribute('aria-current', 'true');
        // the open menu lies over the page inside the window
        const box = await languages.getByRole('list').boundingBox();
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(viewport.width);
        await english.click();
        await expect(page).toHaveURL(/\/en\/$/);
        await expect(page.getByRole('navigation', { name: 'Language' }).locator('summary, button').filter({ visible: true })).toHaveText('Language: English');
        await context.close();
    }
});

test('openLanguageMenuIsAccessible', async ({ page }) => {
    // axe runs as a script — checked here with JavaScript, the menu opened like a visitor does
    for (const viewport of [{ width: 1280, height: 800 }, { width: 390, height: 844 }]) {
        await page.setViewportSize(viewport);
        await page.goto('/');
        await page.getByRole('navigation', { name: 'Sprache' }).locator('summary, button').filter({ visible: true }).click();
        await expect(page.getByRole('navigation', { name: 'Sprache' }).getByRole('link', { name: 'English' })).toBeVisible();
        expect(await violations(page)).toEqual([]);
    }
});

test('menusCloseOnAClickBesideAndEscWhereTheBrowserCan', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/');
    const popover = await page.evaluate(() => CSS.supports('selector(:popover-open)') && CSS.supports('anchor-name: --a'));
    const languages = page.getByRole('navigation', { name: 'Sprache' });
    const toggle = languages.locator('summary, button').filter({ visible: true });
    // exactly one of the two ways is shown: popover where the browser can, otherwise <details>
    await expect(toggle).toHaveCount(1);
    expect(await toggle.evaluate(element => element.tagName)).toBe(popover ? 'BUTTON' : 'SUMMARY');
    test.skip(!popover, 'this browser keeps the <details> menu');

    const english = languages.getByRole('link', { name: 'English' });
    // a click beside it closes the menu
    await toggle.click();
    await expect(english).toBeVisible();
    await page.locator('main').click({ position: { x: 10, y: 300 } });
    await expect(english).toBeHidden();
    // Esc closes it and gives the focus back to the button
    await toggle.click();
    await expect(english).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(english).toBeHidden();
    await expect(toggle).toBeFocused();
    // right below its button, right edges aligned
    await toggle.click();
    const button = await toggle.boundingBox();
    const list = await languages.getByRole('list').boundingBox();
    expect(list.y).toBeGreaterThanOrEqual(button.y + button.height);
    expect(Math.abs(list.x + list.width - (button.x + button.width))).toBeLessThanOrEqual(2);
    // only one menu at a time: opening the menu button closes the languages
    const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
    await menu.getByText('Menü', { exact: true }).filter({ visible: true }).click();
    await expect(menu.getByRole('link', { name: 'Kontakt' })).toBeVisible();
    await expect(english).toBeHidden();
});

test('olderBrowsersKeepTheDetailsMenus', async ({ browser, baseURL }) => {
    // what a browser without popover or anchor positioning shows (the @supports block does not apply there) — the
    // extra style needs the strict Content-Security-Policy switched off, only in this test
    const context = await browser.newContext({ bypassCSP: true, viewport: { width: 390, height: 844 }, baseURL });
    const page = await context.newPage();
    await page.goto('/');
    await page.addStyleTag({ content: '.cayu-header .cayu-menu-popover { display: none !important; } '
        + '.cayu-header .cayu-menu-fallback { display: block !important; }' });
    const languages = page.getByRole('navigation', { name: 'Sprache' });
    await languages.locator('summary').click();
    await expect(languages.getByRole('link', { name: 'English' })).toBeVisible();
    const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
    await menu.locator('summary').click();
    await menu.getByRole('link', { name: 'Kontakt' }).click();
    await expect(page).toHaveURL(new RegExp(`${SITE.contact}$`));
    await context.close();
});

test('searchIsAButtonLikeTheOthersInTheHeader', async ({ page }) => {
    for (const width of [1280, 390]) {
        await page.setViewportSize({ width, height: 800 });
        await page.goto('/');
        const search = page.getByRole('link', { name: 'Suche', exact: true });
        await expect(search.locator('svg')).toHaveCount(1);
        // a control in the header, not a link in a text: no underline, a border like "Leichte Sprache"
        expect(await search.evaluate(link => getComputedStyle(link).textDecorationLine)).toBe('none');
        const easy = page.getByRole('link', { name: 'Leichte Sprache' });
        expect(await search.evaluate(link => getComputedStyle(link).borderTopStyle)).toBe('solid');
        // on a phone the three buttons fit in one row
        const [searchBox, easyBox] = [await search.boundingBox(), await easy.boundingBox()];
        expect(Math.abs(searchBox.y - easyBox.y), String(width)).toBeLessThan(2);
        const languages = page.getByRole('navigation', { name: 'Sprache' }).locator('summary, button').filter({ visible: true });
        expect(Math.abs((await languages.boundingBox()).y - searchBox.y), String(width)).toBeLessThan(2);
    }
});

test('mobileMenuOpensWithoutJavaScript', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ javaScriptEnabled: false, viewport: { width: 390, height: 844 }, baseURL });
    const page = await context.newPage();
    await page.goto('/');
    const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
    await expect(menu.getByRole('link', { name: 'Kontakt' })).toBeHidden();

    await menu.getByText('Menü', { exact: true }).filter({ visible: true }).click();
    await menu.getByRole('link', { name: 'Kontakt' }).click();
    await expect(page).toHaveURL(new RegExp(`${SITE.contact}$`));
    await context.close();
});

test('websiteAndAdminHaveTheirOwnIcons', async ({ page, request }) => {
    // browsers ask for /favicon.ico even without a link — it is there, made when the website is published
    for (const path of ['/favicon.ico', '/apple-touch-icon.png']) {
        const response = await request.get(path);
        expect(response.status(), path).toBe(200);
        expect((await response.body()).length, path).toBeGreaterThan(0);
    }
    await page.goto(SITE.home);
    await expect(page.locator('head link[rel="icon"][href="/favicon.ico"]')).toHaveCount(1);
    await expect(page.locator('head link[rel="apple-touch-icon"]')).toHaveCount(1);
    // the SVG with the first letter only without a logo — linked exactly when it is there
    const svgLinks = await page.locator('head link[href="/favicon.svg"]').count();
    expect((await request.get('/favicon.svg')).status()).toBe(svgLinks ? 200 : 404);

    // the admin: its own icon, to tell it from the website in the tabs
    await page.goto('/admin/');
    await expect(page.locator('head link[rel="icon"]')).toHaveAttribute('href', '/admin/favicon.svg');
    expect((await request.get('/admin/favicon.svg')).status()).toBe(200);
});
