/*
 * The list of people has a column of the areas (ticket #34): "Ganze Website" for admins and for the editorial team without areas, otherwise the
 * names of the chosen menu entries — for the editorial team a button to the dialog.
 */
import { test, expect } from '@playwright/test';
import { createPage, createUser, deletePage, deleteUser, loadMenu, saveMenu, setAreas, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

test('areasHaveTheirOwnColumnWithTheirNames', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Spalte ${suffix}`;
    const label = `E2E Bereich ${suffix}`;
    const area = await createPage(uniqueSlug('e2e-spalte'), label);
    // only this test's own entry is added and removed: the other browser runs the same test on the same menu at the same time
    await saveMenu('MAIN', [...await loadMenu('MAIN'), { labels: { de: label }, pageId: area.id, url: null, level: 0, icon: null, button: false }]);
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.goto('/admin/users');
        const table = page.getByRole('table', { name: 'Benutzer' });
        await expect(table.getByRole('columnheader', { name: 'Bereiche' })).toBeVisible();
        const row = table.getByRole('row').filter({ hasText: name });
        await expect(row.getByRole('button', { name: `Ganze Website, Bereiche von ${name}` })).toBeVisible();

        await setAreas(user.id, [area.id]);
        await page.reload();
        await expect(row.getByRole('button', { name: `${label}, Bereiche von ${name}` })).toBeVisible();
        expect(await violations(page)).toEqual([]);
    } finally {
        await deleteUser(user.id);
        const now = await loadMenu('MAIN');
        await saveMenu('MAIN', now.filter(entry => entry.pageId !== area.id));
        await deletePage(area.id);
    }
});

// Ticket #3: an open invitation shows until when it is valid and can be withdrawn — the person stays.
test('openInvitationShowsItsEndAndCanBeWithdrawn', async ({ page }) => {
    const name = `E2E Einladung ${Math.random().toString(36).slice(2, 7)}`;
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.goto('/admin/users');
        const row = page.getByRole('table', { name: 'Benutzer' }).getByRole('row').filter({ hasText: name });
        await expect(row.getByText(/^Einladung offen bis /)).toBeVisible();
        expect(await violations(page)).toEqual([]);

        await row.getByRole('button', { name: `Einladung von ${name} zurückziehen` }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Einladung zurückziehen' }).click();
        await expect(row.getByText(/^Einladung offen bis /)).toHaveCount(0);
        await expect(row.getByRole('button', { name: `Einladung von ${name} zurückziehen` })).toHaveCount(0);
        await expect(row).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});
