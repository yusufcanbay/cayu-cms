/*
 * Text and image: side by side on wide screens, image on the chosen side — also with the WebP <source> in the picture.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';

let page;
let medium;

test.beforeEach(async () => {
    medium = await uploadMedia('e2e-empfang.png', png(1200, 800, [60, 120, 180]), { de: 'Empfang der Praxis' });
    page = await createPageWith(uniqueSlug('e2e-text-bild'), { de: { title: 'Text und Bild' } }, ['right', 'left'].map(side => ({
        type: 'text-image', id: side, data: { heading: { de: `Bild ${side}` }, text: { de: '<p>Ein kurzer Text.</p>' }, image: medium.id },
        options: { imagePosition: side } })));
});

test.afterEach(async () => {
    await deletePage(page.id);
    await deleteMedia(medium.id);
});

test('imageStandsBesideTheTextOnTheChosenSide', async ({ page: browserPage }) => {
    await publishPage(page.id);
    await browserPage.setViewportSize({ width: 1280, height: 900 });
    await browserPage.goto(`/${page.translations.de.slug}/`);
    // the case that went wrong: the WebP <source> took a grid cell and pushed the image into the next row
    await expect(browserPage.locator('.cayu-text-image source[type="image/webp"]')).toHaveCount(2);

    for (const side of ['right', 'left']) {
        const block = browserPage.locator(`.cayu-text-image--image-${side}`);
        const text = await block.locator('.cayu-text-image__text').boundingBox();
        const image = await block.locator('.cayu-text-image__image').boundingBox();
        // same row: the image starts above the end of the text
        expect(image.y).toBeLessThan(text.y + text.height);
        if (side === 'right') {
            expect(image.x).toBeGreaterThan(text.x + text.width);
        } else {
            expect(image.x + image.width).toBeLessThan(text.x);
        }
    }
});
