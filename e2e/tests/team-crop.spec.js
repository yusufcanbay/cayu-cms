/*
 * Team: the section of a photo is chosen in the editor — dragging moves it, + / − and the slider zoom, a click still
 * changes the image. The website gets the section as a file of its own.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, loadPage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';

let page;
let medium;

test.beforeEach(async () => {
    medium = await uploadMedia('e2e-portrait.png', png(1200, 800, [60, 120, 180]), { de: 'Anna Muster' });
    page = await createPageWith(uniqueSlug('e2e-team-ausschnitt'), { de: { title: 'Team' } }, [{
        type: 'team', id: 't1', data: { members: [{ name: 'Anna Muster', image: medium.id }] } }]);
});

test.afterEach(async () => {
    await deletePage(page.id);
    await deleteMedia(medium.id);
});

test('photoSectionIsDraggedZoomedAndShownOnTheWebsite', async ({ page: browserPage }) => {
    await browserPage.setViewportSize({ width: 1600, height: 1000 });
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const member = () => loadPage(page.id).then(loaded => loaded.content.blocks[0].data.members[0]);
    const photo = frame.getByRole('button', { name: 'Bild ändern' });
    await expect(photo).toHaveAttribute('data-cayu-crop-src', /\/media\//);

    // dragging to the left shows more of the right side
    const box = await photo.boundingBox();
    await browserPage.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
    await browserPage.mouse.down();
    await browserPage.mouse.move(box.x + box.width / 2 - 40, box.y + box.height / 2, { steps: 8 });
    await browserPage.mouse.up();
    await expect.poll(() => member().then(current => current.imageCropX ?? 50)).toBeGreaterThan(50);
    // the drag was no click: no image chooser
    await expect(browserPage.getByRole('dialog')).toHaveCount(0);

    // keyboard: + zooms, saved once
    await photo.focus();
    await browserPage.keyboard.press('+');
    await browserPage.keyboard.press('+');
    await expect.poll(() => member().then(current => current.imageCropZoom)).toBe(120);

    // the slider below the photo
    await frame.locator('[data-cayu-entry]').first().hover();
    const zoom = frame.getByRole('slider', { name: 'Ausschnitt vergrößern' });
    await zoom.fill('200');
    await expect.poll(() => member().then(current => current.imageCropZoom)).toBe(200);

    // on the website: a square file of its own, the original stays
    const saved = await member();
    await publishPage(page.id);
    await browserPage.goto(`/${page.translations.de.slug}/`);
    const image = browserPage.locator('.cayu-team__image');
    // a PNG without transparency is stored as JPEG
    await expect(image).toHaveAttribute('src', new RegExp(`-crop-${saved.imageCropX}-50-200\\.jpg$`));
    await expect(browserPage.locator('.cayu-team source[type="image/webp"]'))
        .toHaveAttribute('srcset', new RegExp(`-crop-${saved.imageCropX}-50-200\\.webp 400w$`));
    await expect(image).toHaveAttribute('width', '400');
    await expect.poll(() => image.evaluate(img => img.complete && img.naturalWidth > 0)).toBe(true);
    const file = await browserPage.request.get(await image.getAttribute('src'));
    expect(file.status()).toBe(200);
    expect(file.headers()['content-type']).toContain('image/jpeg');
});

test('clickOnThePhotoStillChangesTheImageAndWholeImageResets', async ({ page: browserPage }) => {
    await browserPage.setViewportSize({ width: 1600, height: 1000 });
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const member = () => loadPage(page.id).then(loaded => loaded.content.blocks[0].data.members[0]);

    await frame.getByRole('button', { name: 'Bild ändern' }).click();
    await expect(browserPage.getByRole('dialog')).toBeVisible();
    await browserPage.keyboard.press('Escape');

    await frame.getByRole('button', { name: 'Bild ändern' }).focus();
    await browserPage.keyboard.press('+');
    await expect.poll(() => member().then(current => current.imageCropZoom)).toBe(110);
    // over the name the slider stays hidden — the name must stay free to click and type
    await frame.locator('.cayu-team__name').first().hover();
    await expect(frame.locator('.cayu-edit-crop').first()).toHaveCSS('opacity', '0');
    await expect(frame.locator('.cayu-edit-crop').first()).toHaveCSS('pointer-events', 'none');
    await frame.getByRole('button', { name: 'Bild ändern' }).hover();
    await frame.getByRole('button', { name: 'Ganzes Bild' }).click();
    await expect.poll(() => member().then(current => current.imageCropZoom ?? null)).toBeNull();
});
