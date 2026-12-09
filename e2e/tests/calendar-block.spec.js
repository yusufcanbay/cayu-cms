/*
 * The events block showing the calendar (ticket #32), edited where it shows: a click on a date in the preview opens the dialog of dates, the changed
 * title shows in the preview; "+ Termin hinzufügen" makes a date in the category of the block. Checked with axe.
 */
import { test, expect } from '@playwright/test';
import { createEvent, createEventCategory, createPageWith, deleteEvent, deleteEventCategory, deletePage, loadEvents, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

/** A day far ahead, so the date is among the coming ones. */
const DAY = '2030-05-04';

test('aDateOfTheCalendarIsChangedWhereItShows', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const category = await createEventCategory(`E2E Block ${suffix}`);
    const event = await createEvent({ startDate: DAY, titles: { de: `E2E Konzert ${suffix}` }, categories: [category.id], status: 'PUBLISHED' });
    const created = await createPageWith(uniqueSlug('e2e-kalender'), { de: { title: `E2E Kalender ${suffix}` } },
        [{ type: 'events', id: 'b1', data: { source: 'calendar', categories: [category.id] } }]);
    try {
        await page.goto(`/admin/pages/${created.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.getByRole('button', { name: `E2E Konzert ${suffix}`, exact: false }).first().click();
        const dialog = page.getByRole('dialog', { name: 'Termin ändern' });
        await expect(dialog).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await dialog.getByLabel('Titel').first().fill(`E2E Konzert neu ${suffix}`);
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(frame.getByText(`E2E Konzert neu ${suffix}`)).toBeVisible();

        // a new one from the block: in its category, so it shows here
        await frame.getByRole('button', { name: 'Termin hinzufügen' }).click();
        const added = page.getByRole('dialog', { name: 'Neuer Termin' });
        await added.getByLabel('Beginn').fill(DAY);
        await added.getByLabel('Titel').first().fill(`E2E Probe ${suffix}`);
        // the category of the block is ticked already: the closed fold names it, open it shows the tick
        const categories = added.locator('summary', { hasText: 'Kategorien' });
        await expect(categories).toContainText(`E2E Block ${suffix}`);
        await categories.click();
        await expect(added.getByRole('checkbox', { name: `E2E Block ${suffix}` })).toBeChecked();
        await added.getByRole('button', { name: 'Speichern' }).click();
        await expect(frame.getByText(`E2E Probe ${suffix}`)).toBeVisible();
    } finally {
        await deletePage(created.id);
        for (const found of await loadEvents()) {
            if (found.categories.includes(category.id)) {
                await deleteEvent(found.id);
            }
        }
        await deleteEventCategory(category.id);
    }
});
