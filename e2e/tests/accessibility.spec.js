/*
 * Accessibility (WCAG 2.1 AA, axe-core) of the website and the admin — Leitplanke 6.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { deleteMedia, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';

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
    // the demo uses every component: images, gallery, video (about us), map (contact), team photos
    for (const path of ['/', '/en/', '/leichte-sprache/', '/leistungen/', '/team/', '/ueber-uns/', '/en/about-us/', '/kontakt/', '/datenschutz/',
        '/blog/', '/blog/grippeimpfung/', '/gibt-es-nicht/']) {
        await page.goto(path);
        found[path] = await violations(page);
    }
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/');
    await page.getByRole('navigation', { name: 'Hauptmenü' }).getByText('Menü', { exact: true }).filter({ visible: true }).click();
    found.mobileMenuOpen = await violations(page);

    expect(found).toEqual({
        '/': [], '/en/': [], '/leichte-sprache/': [], '/leistungen/': [], '/team/': [], '/ueber-uns/': [], '/en/about-us/': [], '/kontakt/': [],
        '/datenschutz/': [], '/blog/': [], '/blog/grippeimpfung/': [], '/gibt-es-nicht/': [],
        mobileMenuOpen: [],
    });
});

test('hoveredActiveNavigationAndSelectedChipKeepTheirContrast', async ({ page }) => {
    await page.goto('/admin/pages');
    await page.getByRole('navigation', { name: 'Hauptnavigation' }).getByRole('link', { name: 'Seiten' }).hover();
    const found = { navigation: await violations(page) };
    await page.getByRole('link', { name: 'Willkommen', exact: true }).click();
    await page.getByRole('group', { name: 'Sprache der Seite' }).getByRole('button', { pressed: true }).hover();
    found.chip = await violations(page);
    expect(found).toEqual({ navigation: [], chip: [] });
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

    // dialogs and sub-pages: a medium (own one — the library may be empty), a form
    const name = uniqueSlug('e2e-a11y');
    const medium = await uploadMedia(`${name}.png`, png(400, 300));
    try {
        await page.goto('/admin/media');
        await page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) }).click();
        await expect(page.getByRole('dialog', { name: 'Medium bearbeiten' })).toBeVisible();
        found.mediaDialog = await violations(page);
    } finally {
        await deleteMedia(medium.id);
    }
    await page.goto('/admin/forms');
    await page.locator('.cayu-page-link').first().click();
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await expect(page.locator('.pf-spinner')).toHaveCount(0);
    found.formEdit = await violations(page);

    expect(found).toEqual({ '/admin/media': [], '/admin/menu': [], '/admin/settings': [], '/admin/design': [], '/admin/users': [], '/admin/forms': [],
        mediaDialog: [], formEdit: [] });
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

    await page.getByRole('button', { name: 'Seite', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Seite', level: 2 })).toBeVisible();
    found.pagePanel = await violations(page);

    await page.getByRole('button', { name: 'Komponente einfügen' }).click();
    const addDialog = page.getByRole('dialog', { name: 'Komponente einfügen' });
    await expect(addDialog).toBeVisible();
    found.addBlockDialog = await violations(page);
    await addDialog.getByRole('button', { name: 'Abbrechen' }).click();

    // where a link leads: the 🔗 beside the hero's button — also with a message about a wrong address
    await frame.getByRole('button', { name: 'Ziel des Links ändern' }).first().click();
    const linkDialog = page.getByRole('dialog', { name: 'Wohin führt der Link?' });
    await linkDialog.getByText('Andere Website').click();
    await linkDialog.getByRole('button', { name: 'Übernehmen' }).click();
    await expect(linkDialog.getByText('Bitte eine Adresse wie www.beispiel.de eingeben.')).toBeVisible();
    found.linkDialog = await violations(page);
    await linkDialog.getByRole('button', { name: 'Abbrechen' }).click();

    // at its edge: on a hero with a background image the text lies over the middle
    await frame.locator('.cayu-edit-media').first().click({ position: { x: 8, y: 8 } });
    await expect(page.getByRole('dialog', { name: /auswählen$/ })).toBeVisible();
    found.mediaPicker = await violations(page);

    expect(found).toEqual({ editor: [], blockPanel: [], versionsPanel: [], pagePanel: [], addBlockDialog: [], linkDialog: [],
        mediaPicker: [] });
});
