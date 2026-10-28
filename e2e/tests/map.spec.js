/*
 * Map: picture made once on the server (here a test image — the tests never call OpenStreetMap), route link and
 * attribution on the website; in the editor the map is made from the address.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { createPageWith, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];
const ADDRESS = 'Lindenstraße 12, 12345 Musterstadt';

let page;
let picture;

test.afterEach(async () => {
    await deletePage(page.id);
    if (picture) {
        await deleteMedia(picture.id);
        picture = null;
    }
});

test('mapOnTheWebsiteLoadsNothingFromOtherServers', async ({ page: browserPage }) => {
    picture = await uploadMedia(`${uniqueSlug('e2e-karte')}.png`, png(960, 540, [200, 220, 200]));
    page = await createPageWith(uniqueSlug('e2e-anfahrt'), { de: { title: 'Anfahrt' } }, [
        { type: 'map', id: 'map', data: { heading: { de: 'So finden Sie uns' }, address: ADDRESS, map: picture.id,
            lat: 52.52, lon: 13.405 } },
    ]);
    await publishPage(page.id);
    const requests = [];
    browserPage.on('request', (request) => requests.push(new URL(request.url()).host));
    await browserPage.goto(`/${page.translations.de.slug}/`);

    await expect(browserPage.getByRole('img', { name: `Landkarte: Lage von ${ADDRESS}` })).toBeVisible();
    await expect(browserPage.getByRole('link', { name: 'Route planen' }))
        .toHaveAttribute('href', 'https://www.openstreetmap.org/directions?route=%3B52.52%2C13.405');
    await expect(browserPage.getByRole('link', { name: 'OpenStreetMap-Mitwirkende' })).toBeVisible();
    expect(new Set(requests)).toEqual(new Set([new URL(browserPage.url()).host]));

    const result = await new AxeBuilder({ page: browserPage }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});

test('editorAsksForTheAddressBeforeMakingAMap', async ({ page: browserPage }) => {
    page = await createPageWith(uniqueSlug('e2e-anfahrt'), { de: { title: 'Anfahrt' } }, [{ type: 'map', id: 'map' }]);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');

    await frame.getByRole('button', { name: 'Landkarte aus Adresse erstellen' }).click();
    await expect(browserPage.getByRole('alert')).toContainText('Bitte tragen Sie zuerst die Adresse ein.');

    await frame.locator('[data-cayu-block="map"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Landkarte' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await expect(panel.getByText('Lädt einmal ein Kartenbild von OpenStreetMap')).toBeVisible();
    // coordinates are kept by the editor, not typed
    await expect(panel.getByLabel('lat')).toHaveCount(0);

    const result = await new AxeBuilder({ page: browserPage }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});

test('editorNotesAMapMadeForAnOldAddress', async ({ page: browserPage }) => {
    picture = await uploadMedia(`${uniqueSlug('e2e-karte')}.png`, png(960, 540, [200, 220, 200]));
    page = await createPageWith(uniqueSlug('e2e-anfahrt'), { de: { title: 'Anfahrt' } }, [
        { type: 'map', id: 'map', data: { address: ADDRESS, map: picture.id, lat: 52.52, lon: 13.405, mapAddress: ADDRESS } },
    ]);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const notice = frame.locator('.cayu-edit-notice');
    await expect(frame.locator('[data-cayu-block="map"]')).toBeVisible();
    await expect(notice).toHaveCount(0);

    const address = frame.getByRole('textbox', { name: 'Adresse' });
    await address.click();
    await address.press('End');
    await address.pressSequentially(' (Hinterhaus)');
    await expect(notice).toContainText('Die Adresse wurde geändert');

    // back to the address the map was made for → no note
    for (let i = 0; i < ' (Hinterhaus)'.length; i++) {
        await address.press('Backspace');
    }
    await expect(notice).toHaveCount(0);
});
