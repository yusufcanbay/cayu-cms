/*
 * The generated website: only own resources, no JavaScript, strict headers, languages and easy language.
 */
import { test, expect } from '@playwright/test';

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
    await page.getByRole('navigation', { name: 'Sprache' }).getByRole('link', { name: 'English' }).click();
    await expect(page).toHaveURL(/\/en\/$/);
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');

    await page.goto('/');
    await page.getByRole('link', { name: 'Leichte Sprache' }).click();
    await expect(page).toHaveURL(/\/leichte-sprache\/$/);
    await page.getByRole('link', { name: 'Normale Sprache' }).click();
    await expect(page).toHaveURL(/\/$/);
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
