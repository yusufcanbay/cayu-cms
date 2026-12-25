/*
 * Every person in the list shows their areas (ticket #34): "Ganze Website" for admins and for the editorial team without areas, otherwise the
 * names of the chosen menu entries — for the editorial team a button to the dialog.
 */
import { test, expect } from '@playwright/test';
import { createPage, createUser, deletePage, deleteUser, loadMenu, saveMenu, setAreas, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';
import { openPerson } from '../support/people.js';

test('areasShowTheirNamesPerPerson', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Spalte ${suffix}`;
    const label = `E2E Bereich ${suffix}`;
    const area = await createPage(uniqueSlug('e2e-spalte'), label);
    // only this test's own entry is added and removed: the other browser runs the same test on the same menu at the same time
    await saveMenu('MAIN', [...await loadMenu('MAIN'), { labels: { de: label }, pageId: area.id, url: null, level: 0, icon: null, button: false }]);
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.goto('/admin/users');
        const row = await openPerson(page, name);
        await expect(row.getByRole('term').filter({ hasText: 'Bereiche' })).toBeVisible();
        await expect(row.getByRole('button', { name: `Ganze Website, Bereiche von ${name}` })).toBeVisible();

        await setAreas(user.id, [area.id]);
        await page.reload();
        await openPerson(page, name);
        await expect(row.getByRole('button', { name: `${label}, Bereiche von ${name}` })).toBeVisible();
        expect(await violations(page)).toEqual([]);
    } finally {
        await deleteUser(user.id);
        const now = await loadMenu('MAIN');
        await saveMenu('MAIN', now.filter(entry => entry.pageId !== area.id));
        await deletePage(area.id);
    }
});

// The page of the only area deleted: the person stays limited, the list and the dialog say so — not "Ganze Website".
test('deletedAreaStaysALimitInTheList', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Bereich weg ${suffix}`;
    const area = await createPage(uniqueSlug('e2e-bereich-weg'), `E2E Weg ${suffix}`);
    const { user } = await createUser(name, 'EDITOR');
    try {
        await setAreas(user.id, [area.id]);
        await deletePage(area.id);
        await page.goto('/admin/users');
        const row = await openPerson(page, name);
        await row.getByRole('button', { name: `Bereich nicht mehr im Menü, Bereiche von ${name}` }).click();
        const dialog = page.getByRole('dialog', { name: `Bereiche von ${name}` });
        await expect(dialog.getByText('Mindestens ein Bereich dieser Person steht nicht mehr im Menü.')).toBeVisible();
        expect(await violations(page)).toEqual([]);

        // saved with nothing ticked: an admin gives the whole website back on purpose
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(row.getByRole('button', { name: `Ganze Website, Bereiche von ${name}` })).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});

// The list shows what is saved: a refused role or "darf freigeben" goes back to what it was.
test('aRefusedChangeShowsTheSavedValueAgain', async ({ page }) => {
    const name = `E2E Abgelehnt ${Math.random().toString(36).slice(2, 7)}`;
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.route(new RegExp(`/api/admin/users/${user.id}(/reviewer)?$`), (route) => route.fulfill({ status: 403, json: { code: 'auth.refusedByTest' } }));
        await page.goto('/admin/users');
        const row = await openPerson(page, name);
        const role = row.getByRole('combobox', { name: `Rolle von ${name}` });
        await role.selectOption({ label: 'Admin' });
        await expect(page.getByRole('alert')).toBeVisible();
        await expect(role).toHaveValue('EDITOR');

        const reviewer = row.getByRole('checkbox', { name: `${name} darf freigeben` });
        // the drawn box lies over the real one
        await reviewer.click({ force: true });
        await expect(reviewer).not.toBeChecked();
    } finally {
        await deleteUser(user.id);
    }
});

// Without HTTPS the browser has no clipboard: "Link kopiert" would be wrong, the link is selected to copy it by hand.
test('aLinkThatCannotBeCopiedIsSelectedAndSaidSo', async ({ page }) => {
    const name = `E2E Kopieren ${Math.random().toString(36).slice(2, 7)}`;
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.addInitScript(() => Object.defineProperty(navigator, 'clipboard', { value: undefined }));
        await page.goto('/admin/users');
        const row = await openPerson(page, name);
        await row.getByRole('button', { name: `Neuer Link für ${name}` }).click();
        const link = page.getByRole('textbox', { name: 'Link der Einladung' });
        await expect(link).toHaveValue(/\/admin\/invite#.+/);
        await page.getByRole('button', { name: 'Link kopieren' }).click();
        await expect(page.getByRole('alert')).toContainText('Kopieren ging hier nicht.');
        await expect(link).toBeFocused();
        await expect(page.getByText('Link kopiert.')).toHaveCount(0);
        expect(await violations(page)).toEqual([]);
    } finally {
        await deleteUser(user.id);
    }
});

// Ticket #3: an open invitation shows until when it is valid and can be withdrawn — the person stays.
test('openInvitationShowsItsEndAndCanBeWithdrawn', async ({ page }) => {
    const name = `E2E Einladung ${Math.random().toString(36).slice(2, 7)}`;
    const { user } = await createUser(name, 'EDITOR');
    try {
        await page.goto('/admin/users');
        const row = await openPerson(page, name);
        await expect(row.getByText(/^Einladung offen bis /)).toBeVisible();
        expect(await violations(page)).toEqual([]);

        await row.getByRole('button', { name: `Einladung zurückziehen: ${name}` }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Einladung zurückziehen' }).click();
        await expect(row.getByText(/^Einladung offen bis /)).toHaveCount(0);
        await expect(row.getByRole('button', { name: `Einladung zurückziehen: ${name}` })).toHaveCount(0);
        await expect(row).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});
