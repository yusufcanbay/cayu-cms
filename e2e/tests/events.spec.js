/*
 * The calendar in the admin (ticket #32): a category made, a date with time and category entered, changed to a weekly one, deleted — the page and the
 * dialog checked with axe; the people list names the categories of a person of the editorial team.
 */
import { test, expect } from '@playwright/test';
import { createUser, deleteEvent, deleteEventCategory, deleteUser, loadEventCategories, loadEvents, setEventCategories } from '../support/api.js';
import { violations } from '../support/axe.js';

/** A day far ahead, so the date is among the coming ones. */
const DAY = '2030-05-04';
/** Four weeks later: the last time of the weekly date. */
const LAST_TIME = '2030-06-01';

test('aDateIsEnteredChangedAndDeleted', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const category = `E2E Sport ${suffix}`;
    const title = `E2E Sportfest ${suffix}`;
    try {
        await page.goto('/admin/events');
        await expect(page.getByRole('heading', { name: 'Termine', level: 1 })).toBeVisible();

        await page.getByRole('button', { name: 'Neue Kategorie' }).click();
        await page.getByLabel('Name').fill(category);
        await page.getByRole('button', { name: 'Anlegen' }).click();
        await expect(page.getByText(`Die Kategorie „${category}“ ist angelegt.`)).toBeVisible();

        await page.getByRole('button', { name: 'Neuer Termin' }).first().click();
        const dialog = page.getByRole('dialog', { name: 'Neuer Termin' });
        await dialog.getByLabel('Beginn').fill(DAY);
        await dialog.getByLabel('Uhrzeit von').fill('18:00');
        await dialog.getByLabel('Uhrzeit bis').fill('20:30');
        await dialog.getByLabel('Titel').first().fill(title);
        await dialog.getByLabel('Ort').first().fill('Turnhalle');
        // the categories are a fold like the languages: opened first
        await dialog.locator('summary', { hasText: 'Kategorien' }).click();
        await dialog.getByRole('checkbox', { name: category }).check();
        await dialog.getByLabel('Auf der Website zeigen').check();
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText(`„${title}“ ist gespeichert.`)).toBeVisible();

        const coming = page.getByRole('table', { name: 'Kommende Termine' });
        const row = coming.getByRole('row').filter({ hasText: title });
        await expect(row).toContainText('18:00–20:30');
        await expect(row).toContainText(category);
        await expect(row).toContainText('Online');
        expect(await violations(page)).toEqual([]);

        // weekly instead: the end of the repetition is asked for
        await row.getByRole('button', { name: `${title} ändern` }).click();
        const edit = page.getByRole('dialog', { name: 'Termin ändern' });
        await edit.getByLabel('Wiederholen').selectOption('WEEKLY');
        await edit.getByLabel('Zum letzten Mal am').fill(LAST_TIME);
        await edit.getByRole('button', { name: 'Speichern' }).click();
        await expect(row).toContainText('Jede Woche');

        // a senseless date: the reason shows in the dialog, which stays open
        await row.getByRole('button', { name: `${title} ändern` }).click();
        await edit.getByLabel('Uhrzeit bis').fill('17:00');
        await edit.getByRole('button', { name: 'Speichern' }).click();
        await expect(edit.getByText('Die Uhrzeit für das Ende liegt vor dem Beginn.')).toBeVisible();
        await edit.getByRole('button', { name: 'Abbrechen' }).click();

        await row.getByRole('button', { name: `${title} löschen` }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
        await expect(page.getByText(`„${title}“ ist gelöscht.`)).toBeVisible();
    } finally {
        for (const event of await loadEvents()) {
            if (Object.values(event.titles).includes(title)) {
                await deleteEvent(event.id);
            }
        }
        for (const found of await loadEventCategories()) {
            if (Object.values(found.names).includes(category)) {
                await deleteEventCategory(found.id);
            }
        }
    }
});

test('thePeopleListNamesTheCategoriesOfAPerson', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Termine ${suffix}`;
    const category = `E2E Eltern ${suffix}`;
    const { user } = await createUser(name, 'EDITOR');
    let categoryId = null;
    try {
        await page.goto('/admin/events');
        await page.getByRole('button', { name: 'Neue Kategorie' }).click();
        await page.getByLabel('Name').fill(category);
        await page.getByRole('button', { name: 'Anlegen' }).click();
        await expect(page.getByText(`Die Kategorie „${category}“ ist angelegt.`)).toBeVisible();
        categoryId = (await loadEventCategories()).find(found => Object.values(found.names).includes(category)).id;

        await page.goto('/admin/users');
        const row = page.getByRole('table', { name: 'Benutzer' }).getByRole('row').filter({ hasText: name });
        await row.getByRole('button', { name: `Alle Termine, Termine von ${name}` }).click();
        const dialog = page.getByRole('dialog', { name: `Termine von ${name}` });
        // the categories are a fold like the languages: opened first
        await dialog.locator('summary', { hasText: 'Kategorien' }).click();
        await dialog.getByRole('checkbox', { name: category }).check();
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(row.getByRole('button', { name: `${category}, Termine von ${name}` })).toBeVisible();
    } finally {
        await setEventCategories(user.id, []).catch(() => {});
        await deleteUser(user.id);
        if (categoryId) {
            await deleteEventCategory(categoryId);
        }
    }
});
