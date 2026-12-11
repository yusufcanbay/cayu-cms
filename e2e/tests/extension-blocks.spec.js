/*
 * Blocks of a program next to CaYu (here the shop of ../CaYuShop) as an editor uses them: the block is offered under "Erweiterungen", its fields
 * carry the names the shop gives, the products show on the website as CaYu's own blocks do (checked with axe). Needs the shop running with the
 * frame for other programs on — without it the test is skipped (CaYu alone offers no such blocks).
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, loadExtensionBlocks, loadPage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

const HERO = { type: 'hero', id: 'hero', data: { heading: { de: 'Unsere Bäckerei' } } };
const PRODUCTS = 'extension:shop:products';

let page;

test.beforeEach(async () => {
    const blocks = await loadExtensionBlocks();
    test.skip(!blocks.some(block => block.type === PRODUCTS), 'no shop next to CaYu (or the frame for other programs is off)');
});

test.afterEach(async () => {
    if (page) {
        await deletePage(page.id);
        page = null;
    }
});

test('productsOfTheShopInsertedChosenAndPublished', async ({ page: browserPage, browserName }) => {
    const slug = uniqueSlug(`e2e-shop-${browserName}`);
    page = await createPageWith(slug, { de: { title: 'E2E Shop' } }, [HERO]);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: 'Komponente unter Hero einfügen' }).click();

    const dialog = browserPage.getByRole('dialog', { name: 'Komponente einfügen' });
    const extensions = dialog.getByRole('region', { name: 'Erweiterungen' });
    await expect(extensions.getByText('Aus Shop')).toBeVisible();
    await extensions.getByRole('button', { name: /Produkte/ }).click();

    // the fields have the names the shop gives; the category only while the products come from one
    await frame.getByRole('button', { name: 'Einstellungen von Produkte' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await expect(panel.getByRole('heading', { name: 'Produkte' })).toBeVisible();
    // with a heading of its own the cakes are level 3 below it — without one CaYu warns before publishing (heading jumps from 1 to 3)
    await panel.getByLabel('Überschrift').fill('Unsere Torten');
    await panel.getByLabel('Überschrift').press('Tab');
    await panel.getByLabel('Kategorie').selectOption({ label: 'Torten' });
    await expect(browserPage.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();
    // saved one after the other: waited for until both are stored
    const stored = async () => (await loadPage(page.id)).content.blocks.find(block => block.type === PRODUCTS).data;
    await expect.poll(stored).toMatchObject({ category: 'torten', heading: { de: 'Unsere Torten' } });

    await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
    await expect(browserPage.getByText(/^Veröffentlicht: /)).toBeVisible();

    // on the website: the cakes of the shop, pictures from the shop, inside the look of the theme
    await browserPage.goto(`/${slug}/`);
    const products = browserPage.locator('.cayu-extension--products');
    await expect(products.locator('img').first()).toHaveAttribute('src', /^\/shop\//);
    await expect(products.getByRole('heading', { level: 2, name: 'Unsere Torten' })).toBeVisible();
    await expect(products.getByRole('heading', { level: 3 }).first()).toBeVisible();
    expect(await violations(browserPage)).toEqual([]);

    // the shop's link in the header beside the search, with its bag, leads to the shop
    const shopLink = browserPage.locator('.cayu-header__tools').getByRole('link', { name: 'Shop' });
    await expect(shopLink).toHaveAttribute('href', '/shop/');
    await expect(shopLink.locator('svg')).toBeVisible();
});
