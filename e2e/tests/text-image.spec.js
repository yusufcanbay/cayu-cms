/*
 * Text and image: side by side on wide screens, image on the chosen side — also with the WebP <source> in the picture;
 * or the text flows around the image.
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
        const text = await block.locator('.cayu-text-image__body').boundingBox();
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

test('textFlowsAroundTheImageAndOnBelowIt', async ({ page: browserPage }) => {
    const long = Array.from({ length: 30 }, (_, i) => `<li>${2000 + i}: Ein Eintrag im Lebenslauf</li>`).join('');
    await createWrapPage(long);
    await publishPage(page.id);
    await browserPage.setViewportSize({ width: 1280, height: 900 });
    await browserPage.goto(`/${page.translations.de.slug}/`);

    for (const [side, share] of [['right', 0.5], ['left', 1 / 3]]) {
        const block = browserPage.locator(`.cayu-text-image--wrap.cayu-text-image--image-${side}`);
        const box = await block.boundingBox();
        const image = await block.locator('.cayu-text-image__image').boundingBox();
        const text = await block.locator('.cayu-text-image__body').boundingBox();
        // the text runs over the full width (beside the image and on below it), the image sits in its corner at the chosen size
        expect(text.width).toBeGreaterThan(box.width * 0.95);
        expect(Math.abs(image.width - text.width * share)).toBeLessThan(text.width * 0.05);
        if (side === 'right') {
            expect(image.x + image.width).toBeCloseTo(text.x + text.width, 0);
        } else {
            expect(image.x).toBeCloseTo(text.x, 0);
        }
        expect(text.y).toBeLessThan(image.y + image.height);
        expect(text.y + text.height).toBeGreaterThan(image.y + image.height);
    }
});

async function createWrapPage(list) {
    await deletePage(page.id);
    page = await createPageWith(uniqueSlug('e2e-umfliessen'), { de: { title: 'Umfließen' } }, [['right', 'half'], ['left', 'third']]
        .map(([side, size]) => ({ type: 'text-image', id: side, data: { heading: { de: 'Lebenslauf' }, text: { de: `<ul>${list}</ul>` },
            image: medium.id }, options: { arrangement: 'wrap', imagePosition: side, imageSize: size } })));
}
