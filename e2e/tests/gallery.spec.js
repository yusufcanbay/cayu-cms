/*
 * Gallery with many images: "2 rows" hides the rest behind a button (<details>), "one row" scrolls sideways — both
 * without JavaScript, accessible (axe-core), usable with the keyboard.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';
import { violations } from '../support/axe.js';

// three columns: two rows are six images, so the seventh and eighth sit behind "show all"
const COLUMNS = 3;
const IMAGES = 8;
const IMAGE_WIDTH = 1200;
const IMAGE_HEIGHT = 900;
const GREEN = [40, 140, 60];

let page;
let medium;

test.beforeEach(async () => {
    medium = await uploadMedia('e2e-galerie.png', png(IMAGE_WIDTH, IMAGE_HEIGHT, GREEN), { de: 'Garten' });
    const images = Array.from({ length: IMAGES }, () => ({ image: medium.id }));
    page = await createPageWith(uniqueSlug('e2e-galerie'), { de: { title: 'Galerie' } }, [
        { type: 'gallery', id: 'rows', data: { heading: { de: 'In Reihen' }, images }, options: { columns: COLUMNS, display: 'rows' } },
        { type: 'gallery', id: 'scroll', data: { heading: { de: 'Zum Blättern' }, images }, options: { columns: COLUMNS, display: 'scroll' } },
    ]);
});

test.afterEach(async () => {
    await deletePage(page.id);
    await deleteMedia(medium.id);
});

test('galleryInTwoRowsOpensTheRestAndScrollRowWorksWithTheKeyboard', async ({ page: browserPage }) => {
    await publishPage(page.id);
    await browserPage.goto(`/${page.translations.de.slug}/`);

    const rows = browserPage.getByRole('region', { name: 'In Reihen' });
    const images = rows.getByRole('img', { name: 'Garten' });
    await expect(images.filter({ visible: true })).toHaveCount(COLUMNS + COLUMNS);
    await rows.getByText(`Alle ${IMAGES} Bilder zeigen`).click();
    await expect(images.filter({ visible: true })).toHaveCount(IMAGES);
    await expect(rows.getByText('Weniger Bilder zeigen')).toBeVisible();

    // the row is reached with Tab and scrolled with the arrow keys
    const row = browserPage.getByRole('region', { name: 'Bilder zum Durchblättern' });
    await row.focus();
    await expect(row).toBeFocused();
    await browserPage.keyboard.press('ArrowRight');
    await expect.poll(() => row.evaluate((element) => element.scrollLeft)).toBeGreaterThan(0);

    await expect(browserPage.locator('script')).toHaveCount(0);
    expect(await violations(browserPage)).toEqual([]);
});
