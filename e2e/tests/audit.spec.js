/*
 * Log: changes with time, person and name — also after deleting; reachable from the navigation, accessible.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { createPage, deletePage, uniqueSlug } from '../support/api.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

test.use({ reducedMotion: 'reduce' });

test('logShowsWhoChangedWhatEvenAfterDeleting', async ({ page }) => {
    const title = `Protokoll ${uniqueSlug('p')}`;
    const created = await createPage(uniqueSlug('e2e-protokoll'), title);
    await deletePage(created.id);

    await page.goto('/admin/pages');
    await page.getByRole('navigation', { name: 'Hauptnavigation' }).getByRole('link', { name: 'Protokoll' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Protokoll' })).toBeVisible();
    const deleted = page.getByRole('row').filter({ hasText: `Seite „${title}“ – gelöscht` });
    await expect(deleted).toBeVisible();
    // changes over the admin token (scripts) have no person
    await expect(deleted).toContainText('Skript (Admin-Token)');
    await expect(page.getByRole('row').filter({ hasText: `Seite „${title}“ – angelegt` })).toBeVisible();

    const result = await new AxeBuilder({ page }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});
