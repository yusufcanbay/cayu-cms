/*
 * The generated website: only own resources, no JavaScript, strict headers, languages and easy language.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

const PAGES = ['/', '/en/', '/leichte-sprache/', '/leistungen/', '/kontakt/', '/impressum/', '/datenschutz/', '/blog/', '/blog/grippeimpfung/'];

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
        await page.goto(path);
        await expect(page.locator('h1')).toHaveCount(1);
    }
    expect(foreign).toEqual([]);
    expect(scripts).toEqual([]);
});

test('strictSecurityHeaders', async ({ request }) => {
    const headers = (await request.get('/')).headers();
    expect(headers['content-security-policy']).toContain("default-src 'self'");
    expect(headers['content-security-policy']).toContain("frame-ancestors 'none'");
    expect(headers['x-content-type-options']).toBe('nosniff');
    expect(headers['x-frame-options']).toBe('DENY');
    expect(headers['server']).toBeUndefined();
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
    await languages.getByText('Sprache: Deutsch').click();
    await languages.getByRole('link', { name: 'English' }).click();
    await expect(page).toHaveURL(/\/en\/$/);
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');

    await page.goto('/');
    await page.getByRole('link', { name: 'Leichte Sprache' }).click();
    await expect(page).toHaveURL(/\/leichte-sprache\/$/);
    await page.getByRole('link', { name: 'Normale Sprache' }).click();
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
        const toggle = languages.locator('summary');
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
        await expect(page.getByRole('navigation', { name: 'Language' }).locator('summary')).toHaveText('Language: English');
        await context.close();
    }
});

test('openLanguageMenuIsAccessible', async ({ page }) => {
    // axe runs as a script — checked here with JavaScript, the menu opened like a visitor does
    for (const viewport of [{ width: 1280, height: 800 }, { width: 390, height: 844 }]) {
        await page.setViewportSize(viewport);
        await page.goto('/');
        await page.getByRole('navigation', { name: 'Sprache' }).locator('summary').click();
        await expect(page.getByRole('navigation', { name: 'Sprache' }).getByRole('link', { name: 'English' })).toBeVisible();
        const results = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
        expect(results.violations.map(v => v.id)).toEqual([]);
    }
});

test('mobileMenuOpensWithoutJavaScript', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ javaScriptEnabled: false, viewport: { width: 390, height: 844 }, baseURL });
    const page = await context.newPage();
    await page.goto('/');
    const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
    await expect(menu.getByRole('link', { name: 'Kontakt' })).toBeHidden();

    await menu.getByText('Menü', { exact: true }).click();
    await menu.getByRole('link', { name: 'Kontakt' }).click();
    await expect(page).toHaveURL(/\/kontakt\/$/);
    await context.close();
});
