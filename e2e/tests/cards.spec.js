/*
 * Cards with photos of different shapes side by side: as they are, or all cut to the same shape (option imageShape); WhatsApp as the icon of a card.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';
import { violations } from '../support/axe.js';

/** Landscape, as the option "same" cuts every photo (4:3). */
const SAME_SHAPE = 4 / 3;

let page;
let photos;

/** One upright and one wide photo in a row. */
async function cardsPage(options) {
    photos = [
        await uploadMedia('e2e-hoch.png', png(600, 900, [60, 120, 160]), { de: 'Hohes Foto' }),
        await uploadMedia('e2e-breit.png', png(1600, 600, [160, 120, 60]), { de: 'Breites Foto' }),
    ];
    page = await createPageWith(uniqueSlug('e2e-karten'), { de: { title: 'Karten' } }, [
        { type: 'cards', id: 'cards', data: { items: [
            { title: { de: 'Hoch' }, image: photos[0].id },
            { title: { de: 'Breit' }, image: photos[1].id, icon: 'whatsapp' },
        ] }, options: { columns: 2, ...options } },
    ]);
    await publishPage(page.id);
}

/** Width divided by height of each photo as shown. */
function shapes(browser) {
    return browser.locator('.cayu-card__image').evaluateAll(images => images.map(image => {
        const box = image.getBoundingClientRect();
        return box.width / box.height;
    }));
}

test.afterEach(async () => {
    await deletePage(page.id);
    for (const photo of photos) {
        await deleteMedia(photo.id);
    }
});

test('photosOfDifferentShapesAreCutToTheSame', async ({ page: browser }) => {
    await cardsPage({ imageShape: 'same' });
    await browser.goto(`/${page.translations.de.slug}/`);
    for (const shape of await shapes(browser)) {
        expect(shape).toBeCloseTo(SAME_SHAPE, 1);
    }
    await expect(browser.locator('.cayu-card__icon svg')).toHaveCount(1);
    expect(await violations(browser)).toEqual([]);
});

test('photosKeepTheirShapeWithoutAChoice', async ({ page: browser }) => {
    await cardsPage({});
    await browser.goto(`/${page.translations.de.slug}/`);
    const [upright, wide] = await shapes(browser);
    expect(upright).toBeLessThan(1);
    expect(wide).toBeGreaterThan(2);
});
