/*
 * Media library and choosing images in the editor.
 */
import { test, expect } from '@playwright/test';
import { png } from '../support/images.js';
import { createPageWith, deleteMedia, deletePage, findMediaByName, loadPage, uniqueSlug } from '../support/api.js';

test('imageIsUploadedDescribedAndDeleted', async ({ page }) => {
    const name = uniqueSlug('e2e-bild');
    await page.goto('/admin/media');
    await page.getByLabel('Hochladen').setInputFiles({ name: `${name}.png`, mimeType: 'image/png', buffer: png(1200, 800) });
    await expect(page.getByText('1 Datei(en) hochgeladen.')).toBeVisible();

    // no alpha → stored as JPEG; the card says the alt text is missing
    const card = page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) });
    await expect(card.getByText('Alt-Text fehlt')).toBeVisible();

    await card.click();
    const dialog = page.getByRole('dialog', { name: 'Medium bearbeiten' });
    await expect(dialog.getByText('1200 × 800 px')).toBeVisible();
    await dialog.getByLabel('Bildbeschreibung (Alt-Text) DE', { exact: true }).fill('Blaue Fläche');
    await dialog.getByRole('button', { name: 'Speichern' }).click();
    await expect(page.getByText(`„${name}.jpg“ ist gespeichert.`)).toBeVisible();
    await expect(page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) }).getByText('Alt-Text fehlt')).toHaveCount(0);

    await page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) }).click();
    await page.getByRole('dialog', { name: 'Medium bearbeiten' }).getByRole('button', { name: 'Löschen' }).click();
    await page.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
    await expect(page.getByText(`„${name}.jpg“ ist gelöscht.`)).toBeVisible();
});

/** Drags a file onto the target like from the desktop: enter (the drop zone lights up), then drop. */
async function dropFile(target, name, bytes) {
    const transfer = await target.page().evaluateHandle(({ name, bytes }) => {
        const data = new DataTransfer();
        data.items.add(new File([new Uint8Array(bytes)], name, { type: 'image/png' }));
        return data;
    }, { name, bytes: [...bytes] });
    await target.dispatchEvent('dragenter', { dataTransfer: transfer });
    await target.dispatchEvent('dragover', { dataTransfer: transfer });
    return transfer;
}

test('filesAreDroppedOntoTheVisibleDropZone', async ({ page }) => {
    const name = uniqueSlug('e2e-gezogen');
    await page.goto('/admin/media');
    const zone = page.locator('.cayu-dropzone');
    await expect(zone.getByText('Dateien hierher ziehen')).toBeVisible();
    await expect(zone.getByLabel('Hochladen')).toBeAttached();

    const transfer = await dropFile(zone, `${name}.png`, png(400, 300));
    await expect(zone.getByText('Loslassen zum Hochladen')).toBeVisible();
    await expect(zone).toHaveClass(/cayu-dropzone--active/);
    await zone.dispatchEvent('drop', { dataTransfer: transfer });
    await expect(page.getByText('1 Datei(en) hochgeladen.')).toBeVisible();
    await expect(zone).not.toHaveClass(/cayu-dropzone--active/);
    await deleteMedia((await findMediaByName(`${name}.jpg`)).id);
});

test('imageIsDroppedIntoThePickerInTheEditor', async ({ page }) => {
    const name = uniqueSlug('e2e-picker');
    const created = await createPageWith(uniqueSlug('e2e-ziehseite'), { de: { title: 'Ziehen' } },
        [{ type: 'image', id: 'img', data: {} }]);
    try {
        await page.goto(`/admin/pages/${created.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.getByRole('button', { name: 'Bild auswählen' }).click();
        const picker = page.getByRole('dialog', { name: 'Bild auswählen' });
        await expect(picker.getByText('Bilder (JPEG, PNG, WebP) bis 50 MB.')).toBeVisible();
        const transfer = await dropFile(picker, `${name}.png`, png(400, 300));
        await expect(picker.getByText('Loslassen zum Hochladen')).toBeVisible();
        await picker.dispatchEvent('drop', { dataTransfer: transfer });
        // one new image: that is the choice
        await expect(frame.getByRole('button', { name: 'Bild ändern' })).toBeVisible();
    } finally {
        await deletePage(created.id);
        const media = await findMediaByName(`${name}.jpg`);
        if (media) {
            await deleteMedia(media.id);
        }
    }
});

test('largePhotoIsMadeSmallerOnUpload', async ({ page }) => {
    const name = uniqueSlug('e2e-gross');
    await page.goto('/admin/media');
    await page.getByLabel('Hochladen').setInputFiles({ name: `${name}.png`, mimeType: 'image/png', buffer: png(4000, 3000) });
    await expect(page.getByText('1 Datei(en) hochgeladen.')).toBeVisible();
    await page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) }).click();
    const dialog = page.getByRole('dialog', { name: 'Medium bearbeiten' });
    await expect(dialog.getByText('2560 × 1920 px')).toBeVisible();
    await expect(dialog.getByText('Kleinere Versionen für die Website: 480, 960, 1600 px breit')).toBeVisible();
    await dialog.getByRole('button', { name: 'Abbrechen' }).click();
    await deleteMedia((await findMediaByName(`${name}.jpg`)).id);
});

test('fileWithWrongContentIsRefused', async ({ page }) => {
    await page.goto('/admin/media');
    await page.getByLabel('Hochladen').setInputFiles({ name: 'logo.png', mimeType: 'image/png', buffer: Buffer.from('<svg onload="alert(1)"/>') });
    // it starts like a drawing, but without the SVG namespace no browser draws it — the reason is said
    await expect(page.getByRole('alert')).toContainText('logo.png: Die Datei ist keine SVG-Zeichnung');
});

test('refusedDrawingSaysWhy', async ({ page }) => {
    await page.goto('/admin/media');
    const doctype = '<?xml version="1.0"?><!DOCTYPE svg [<!ENTITY a "x">]><svg xmlns="http://www.w3.org/2000/svg" width="9" height="9">&a;</svg>';
    await page.getByLabel('Hochladen').setInputFiles({ name: 'bombe.svg', mimeType: 'image/svg+xml', buffer: Buffer.from(doctype) });
    await expect(page.getByRole('alert')).toContainText('bombe.svg: Die SVG-Datei enthält einen DOCTYPE oder eigene Entities.');
});

test('imageIsChosenInTheEditorAndPublishedWithSizesAndWebp', async ({ page, request }) => {
    const name = uniqueSlug('e2e-editorbild');
    const created = await createPageWith(uniqueSlug('e2e-bildseite'), { de: { title: 'Bildseite' } },
        [{ type: 'image', id: 'img', data: {} }]);
    let mediaId = null;
    try {
        await page.goto(`/admin/pages/${created.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.getByRole('button', { name: 'Bild auswählen' }).click();

        const picker = page.getByRole('dialog', { name: 'Bild auswählen' });
        await picker.getByLabel('Hochladen').setInputFiles({ name: `${name}.png`, mimeType: 'image/png', buffer: png(1200, 800) });
        await expect(frame.getByRole('button', { name: 'Bild ändern' })).toBeVisible();
        // the image really loads in the editor preview (not just its alt text)
        await expect.poll(() => frame.getByRole('button', { name: 'Bild ändern' }).evaluate(img => img.naturalWidth)).toBeGreaterThan(0);
        mediaId = (await findMediaByName(`${name}.jpg`)).id;
        expect((await loadPage(created.id)).content.blocks[0].data.image).toBe(mediaId);

        // without a description the image is a missing text: marked, and the page cannot go online
        await expect(frame.getByRole('button', { name: 'Bild ändern' })).toHaveClass(/cayu-missing/);
        await page.getByRole('button', { name: 'Veröffentlichen' }).click();
        await expect(page.getByRole('alert')).toBeVisible();
        await frame.locator('[data-cayu-block="img"]').hover();
        await frame.getByRole('button', { name: 'Einstellungen von Bild' }).click();
        const alt = page.getByRole('complementary', { name: 'Einstellungen' }).getByLabel(/Bildbeschreibung/);
        await alt.fill('Blaue Fläche');
        await alt.blur();
        await expect(frame.getByRole('button', { name: 'Bild ändern' })).not.toHaveClass(/cayu-missing/);

        await page.getByRole('button', { name: 'Veröffentlichen' }).click();
        await expect(page.getByText('Veröffentlicht: DE.')).toBeVisible();
        const html = await (await request.get(`/${created.translations.de.slug}/`)).text();
        expect(html).toContain(`srcset="/media/${mediaId}/${name}-480.jpg 480w, /media/${mediaId}/${name}-960.jpg 960w, /media/${mediaId}/${name}.jpg 1200w"`);
        expect((await request.get(`/media/${mediaId}/${name}-480.jpg`)).status()).toBe(200);

        // WebP next to it: smaller, chosen by the browser; JPEG stays for old devices
        expect(html).toContain(`<source type="image/webp" srcset="/media/${mediaId}/${name}-480.webp 480w, /media/${mediaId}/${name}-960.webp 960w, /media/${mediaId}/${name}.webp 1200w"`);
        const webp = await request.get(`/media/${mediaId}/${name}-960.webp`);
        expect(webp.status()).toBe(200);
        expect(webp.headers()['content-type']).toBe('image/webp');
        await page.goto(`/${created.translations.de.slug}/`);
        await expect.poll(() => page.locator('main img').first().evaluate(img => img.currentSrc)).toMatch(/\.webp$/);
    } finally {
        await deletePage(created.id);
        if (mediaId) {
            await deleteMedia(mediaId);
        }
    }
});
