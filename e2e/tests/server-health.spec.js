/*
 * The state of the server under Settings: the people of a website have no access to the server, so the admin shows what runs behind it —
 * the same checks Docker reads (/q/health/ready, closed to the outside).
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

test('stateOfTheServerShowsEveryPartInWordsAndIsCheckedAgain', async ({ page, request }) => {
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Zustand des Servers' });
    await expect(section.getByText('Alles in Ordnung.')).toBeVisible();
    // each part says in words that it is fine — not by colour alone — and the folders how much room is left
    for (const part of ['Datenbank', 'Ordner der Website', 'Ordner der Medien']) {
        const line = section.getByRole('listitem').filter({ hasText: part });
        await expect(line.getByText('In Ordnung')).toBeVisible();
    }
    await expect(section.getByRole('listitem').filter({ hasText: 'Ordner der Medien' }).getByText(/frei$/)).toBeVisible();
    expect(await violations(page)).toEqual([]);

    await section.getByRole('button', { name: 'Erneut prüfen' }).click();
    await expect(section.getByText('Alles in Ordnung.')).toBeVisible();

    // the checks themselves stay inside the server
    expect((await request.get('/q/health/ready')).status()).toBe(404);
});
