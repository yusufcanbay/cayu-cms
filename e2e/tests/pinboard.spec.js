/*
 * The pinboard (ticket #55): a note written in the admin with picture, link and its own last day shows on the website and is taken off, put up again and
 * deleted; in the editor a click on a note opens it and "Aushang hinzufügen" makes one. Page, dialog and website checked with axe, also on a phone.
 */
import { test, expect } from '@playwright/test';
import { createNote, createPageWith, deleteMedia, deleteNote, deletePage, loadNotes, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { violations } from '../support/axe.js';
import { png } from '../support/images.js';

const MS_PER_DAY = 24 * 60 * 60 * 1000;
/** The last day suggested: four weeks from today (PinboardModel.DAYS_SHOWN). */
const DAYS_SUGGESTED = 28;
/** Another day than the one suggested. */
const OTHER_DAY = '2030-05-04';
/** A small phone (320 CSS pixels: WCAG 1.4.10). */
const PHONE = { width: 320, height: 640 };
const PINBOARD = [{ type: 'pinboard', id: 'p1', data: { shown: 'all', heading: { de: 'Schwarzes Brett' } } }];

/** A day from today as the browser of the test counts it (YYYY-MM-DD). */
const dayFromNow = (days) => {
    const now = new Date();
    return new Date(Date.UTC(now.getFullYear(), now.getMonth(), now.getDate()) + days * MS_PER_DAY).toISOString().slice(0, 10);
};

async function removeNotes(suffix) {
    for (const note of await loadNotes()) {
        if (note.texts.de?.title.includes(suffix)) {
            await deleteNote(note.id);
        }
    }
}

test('aNoteIsWrittenShownTakenOffPutUpAgainAndDeleted', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const title = `E2E Pullover ${suffix}`;
    const picture = await uploadMedia(`e2e-pullover-${suffix}.png`, png(800, 600, [40, 90, 160]), { de: 'Blauer Pullover' });
    const slug = uniqueSlug('e2e-pinnwand');
    const site = await createPageWith(slug, { de: { title: `E2E Pinnwand ${suffix}` } }, PINBOARD);
    try {
        await publishPage(site.id);
        await page.goto('/admin/pinboard');
        await expect(page.getByRole('heading', { name: 'Aushänge', level: 1 })).toBeVisible();
        await page.getByRole('button', { name: 'Neuer Aushang' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neuer Aushang' });
        await expect(dialog.getByLabel('Sichtbar bis')).toHaveValue(dayFromNow(DAYS_SUGGESTED));
        await dialog.getByLabel('Titel').first().fill(title);
        await dialog.getByLabel('Text').first().fill('Blau, Größe 128.\nLiegt im Büro.');
        await dialog.getByLabel('Sichtbar bis').fill(OTHER_DAY);

        await dialog.getByRole('button', { name: 'Foto wählen' }).click();
        // named without its ending: a PNG without transparency is stored as JPEG
        await page.getByRole('dialog', { name: 'Bild auswählen' }).getByRole('button', { name: `e2e-pullover-${suffix}` }).click();
        await expect(dialog.getByRole('button', { name: 'Foto entfernen' })).toBeVisible();
        await dialog.getByRole('button', { name: 'Ziel wählen' }).click();
        const link = page.getByRole('dialog', { name: 'Wohin führt der Link?' });
        await link.getByText('Andere Website').click();
        await link.getByLabel('Adresse der Website').fill('www.example.org');
        await link.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(dialog).toContainText('Website: https://www.example.org');
        await dialog.getByLabel('Auf der Website zeigen').check();
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText(`„${title}“ ist gespeichert.`)).toBeVisible();
        const row = page.getByRole('table', { name: 'Aktuelle Aushänge' }).getByRole('row').filter({ hasText: title });
        await expect(row).toContainText('4. Mai 2030');
        await expect(row).toContainText('Online');
        expect(await violations(page)).toEqual([]);

        // on the website, wide and on a phone without scrolling sideways
        await page.goto(`/${slug}/`);
        const note = page.getByRole('listitem').filter({ hasText: title });
        await expect(note).toContainText('Liegt im Büro.');
        await expect(note).toContainText('4. Mai 2030');
        await expect(note.getByRole('img', { name: 'Blauer Pullover' })).toBeVisible();
        // browsers put a space before the part only screen readers get
        await expect(note.getByRole('link', { name: new RegExp(`^Mehr dazu ?: ${title}$`) })).toHaveAttribute('href', 'https://www.example.org');
        expect(await violations(page)).toEqual([]);
        await page.setViewportSize(PHONE);
        expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(PHONE.width);
        expect(await violations(page)).toEqual([]);

        // off, on again, deleted
        await page.setViewportSize({ width: 1280, height: 720 });
        const switched = async (online) => {
            await page.goto('/admin/pinboard');
            await row.getByRole('button', { name: `${title} ändern` }).click();
            const edit = page.getByRole('dialog', { name: 'Aushang ändern' });
            await expect(edit.getByLabel('Sichtbar bis')).toHaveValue(OTHER_DAY);
            await edit.getByLabel('Auf der Website zeigen').setChecked(online);
            await edit.getByRole('button', { name: 'Speichern' }).click();
            await expect(page.getByText(`„${title}“ ist gespeichert.`)).toBeVisible();
            await page.goto(`/${slug}/`);
        };
        await switched(false);
        await expect(page.getByText(title)).toHaveCount(0);
        await switched(true);
        await expect(page.getByText(title).first()).toBeVisible();
        await page.goto('/admin/pinboard');
        await row.getByRole('button', { name: `${title} löschen` }).click();
        await page.getByRole('alertdialog', { name: 'Aushang löschen?' }).getByRole('button', { name: 'Löschen' }).click();
        await expect(page.getByText(`„${title}“ ist gelöscht.`)).toBeVisible();
        await page.goto(`/${slug}/`);
        await expect(page.getByText(title)).toHaveCount(0);
    } finally {
        await removeNotes(suffix);
        await deletePage(site.id);
        await deleteMedia(picture.id);
    }
});

test('aNoteIsChangedAndMadeWhereItShows', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    await createNote({ visibleUntil: OTHER_DAY, texts: { de: { title: `E2E Helfer ${suffix}`, text: 'Für das Sommerfest.' } }, status: 'PUBLISHED' });
    const created = await createPageWith(uniqueSlug('e2e-brett'), { de: { title: `E2E Brett ${suffix}` } }, PINBOARD);
    try {
        await page.goto(`/admin/pages/${created.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.getByRole('button', { name: `E2E Helfer ${suffix}`, exact: false }).first().click();
        const dialog = page.getByRole('dialog', { name: 'Aushang ändern' });
        await expect(dialog).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await dialog.getByLabel('Titel').first().fill(`E2E Helfer neu ${suffix}`);
        await dialog.getByRole('button', { name: 'Speichern' }).click();
        await expect(frame.getByText(`E2E Helfer neu ${suffix}`).first()).toBeVisible();

        await frame.getByRole('button', { name: 'Aushang hinzufügen' }).click();
        const added = page.getByRole('dialog', { name: 'Neuer Aushang' });
        await added.getByLabel('Titel').first().fill(`E2E Flohmarkt ${suffix}`);
        await added.getByLabel('Text').first().fill('Am Samstag im Hof.');
        await added.getByRole('button', { name: 'Speichern' }).click();
        // not released yet: the editor shows it as a draft
        await expect(frame.locator('.cayu-pinboard__note--draft').filter({ hasText: `E2E Flohmarkt ${suffix}` })).toContainText('Entwurf');

        // its bin deletes only this note: cancelled it stays, confirmed it goes, the other one stays
        const bin = frame.getByRole('button', { name: `E2E Helfer neu ${suffix} löschen`, exact: true });
        await bin.click();
        const question = page.getByRole('alertdialog', { name: 'Aushang löschen?' });
        await question.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(bin).toBeVisible();
        await bin.click();
        await question.getByRole('button', { name: 'Löschen' }).click();
        await expect(frame.getByText(`E2E Helfer neu ${suffix}`)).toHaveCount(0);
        await expect(frame.getByText(`E2E Flohmarkt ${suffix}`).first()).toBeVisible();
        expect((await loadNotes()).some(note => note.texts.de?.title === `E2E Helfer neu ${suffix}`)).toBe(false);
    } finally {
        await deletePage(created.id);
        await removeNotes(suffix);
    }
});
