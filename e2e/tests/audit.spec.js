/*
 * Log: changes with time, person and name — also after deleting; reachable from the navigation, accessible.
 */
import { test, expect } from '@playwright/test';
import { createPage, deletePage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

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

    expect(await violations(page)).toEqual([]);
});

test('logIsSearchedFilteredSortedAndCountedOnItsOwn', async ({ page }) => {
    const title = `Protokollsuche ${uniqueSlug('s')}`;
    const created = await createPage(uniqueSlug('e2e-protokollsuche'), title);
    await deletePage(created.id);

    await page.goto('/admin/audit');
    const log = page.getByRole('region', { name: 'Protokoll' });
    // the page comes first, the number of all entries follows on its own
    await expect(log.locator('.pf-table-count')).toHaveText(/Einträge: \d+/);

    // the name, in part: the creation and the deletion of this page, and how many
    await log.getByRole('searchbox', { name: 'Suchen …' }).fill(title.toUpperCase().slice(0, -2));
    await expect(log.getByRole('row')).toHaveCount(3);
    await expect(log.locator('.pf-table-count')).toHaveText('Einträge: 2');

    // only the deletion
    await log.getByLabel('Aktion').selectOption({ label: 'gelöscht' });
    await expect(log.getByRole('row')).toHaveCount(2);
    await expect(log.getByRole('row').nth(1)).toContainText(`Seite „${title}“ – gelöscht`);
    await expect(log.locator('.pf-table-count')).toHaveText('Einträge: 1');

    // all actions again, oldest first: the creation is on top
    await log.getByLabel('Aktion').selectOption({ label: 'Alle' });
    await log.getByRole('button', { name: /Zeit/ }).click();
    await expect(log.getByRole('row').nth(1)).toContainText(`Seite „${title}“ – angelegt`);

    expect(await violations(page)).toEqual([]);
});
