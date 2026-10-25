/*
 * Accessibility (WCAG 2.1 AA, axe-core) of the website and the admin — Leitplanke 6.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

test.use({ reducedMotion: 'reduce' });

async function violations(page) {
    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    // Guard: the page was really checked (an empty result must not come from an empty page)
    expect(result.passes.length).toBeGreaterThan(5);
    return result.violations.map((v) => `${v.id} (${v.impact}): ${v.help} — ${v.nodes.map((n) => n.target.join(' ')).slice(0, 5).join(' | ')}`);
}

test('websitePagesHaveNoAccessibilityViolations', async ({ page }) => {
    const found = {};
    for (const path of ['/', '/en/', '/leichte-sprache/', '/leistungen/', '/team/', '/kontakt/', '/datenschutz/', '/blog/', '/blog/grippeimpfung/', '/gibt-es-nicht/']) {
        await page.goto(path);
        found[path] = await violations(page);
    }
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/');
    await page.getByRole('navigation', { name: 'Hauptmenü' }).getByText('Menü', { exact: true }).click();
    found.mobileMenuOpen = await violations(page);

    expect(found).toEqual({
        '/': [], '/en/': [], '/leichte-sprache/': [], '/leistungen/': [], '/team/': [], '/kontakt/': [], '/datenschutz/': [], '/blog/': [], '/blog/grippeimpfung/': [], '/gibt-es-nicht/': [],
        mobileMenuOpen: [],
    });
});

test('adminPagesHaveNoAccessibilityViolations', async ({ page }) => {
    await page.goto('/admin/pages');
    await expect(page.getByRole('row', { name: /Willkommen/ })).toBeVisible();
    const found = { pageList: await violations(page) };

    await page.getByRole('button', { name: 'Neue Seite' }).click();
    await expect(page.getByRole('dialog', { name: 'Neue Seite' })).toBeVisible();
    found.newPageDialog = await violations(page);

    expect(found).toEqual({ pageList: [], newPageDialog: [] });
});

test('mediaMenuAndSettingsHaveNoAccessibilityViolations', async ({ page }) => {
    const found = {};
    for (const [path, title] of [['/admin/media', 'Medien'], ['/admin/menu', 'Menü'], ['/admin/settings', 'Einstellungen'], ['/admin/design', 'Design'], ['/admin/users', 'Benutzer'], ['/admin/forms', 'Formulare']]) {
        await page.goto(path);
        await expect(page.getByRole('heading', { level: 1, name: title })).toBeVisible();
        found[path] = await violations(page);
    }
    expect(found).toEqual({ '/admin/media': [], '/admin/menu': [], '/admin/settings': [], '/admin/design': [], '/admin/users': [], '/admin/forms': [] });
});

test.describe('without sign-in', () => {
    test.use({ extraHTTPHeaders: {} });

    test('loginPageHasNoAccessibilityViolations', async ({ page }) => {
        await page.goto('/admin/');
        await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|CaYu CMS einrichten)$/ })).toBeVisible();
        expect(await violations(page)).toEqual([]);
    });
});

test('editorHasNoAccessibilityViolations', async ({ page }) => {
    await page.goto('/admin/pages');
    await page.getByRole('link', { name: 'Willkommen', exact: true }).click();
    const frame = page.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('[data-cayu-block]').first()).toBeVisible();
    const found = { editor: await violations(page) };

    await frame.locator('[data-cayu-block="hours"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Öffnungszeiten' }).click();
    await expect(page.getByRole('complementary', { name: 'Einstellungen' })).toBeVisible();
    found.blockPanel = await violations(page);

    await page.getByRole('button', { name: 'Versionen' }).click();
    await expect(page.getByRole('heading', { name: 'Versionen' })).toBeVisible();
    await expect(page.getByRole('complementary').getByRole('listitem').first()).toBeVisible();
    found.versionsPanel = await violations(page);

    expect(found).toEqual({ editor: [], blockPanel: [], versionsPanel: [] });
});
