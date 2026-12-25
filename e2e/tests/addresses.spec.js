/*
 * Addresses of the website: typed in the side panel of a contact box, changed on every page that shows them — at once,
 * also online. A new address is made right there, an unused one deleted there. The test brings its own address and
 * pages; the website's main address stays as it is (one is made only if there is none, and removed again).
 */
import { test, expect } from '@playwright/test';
import { createAddress, createPageWith, deleteAddress, deletePage, loadAddresses, loadPage, publishPage, saveAddress, uniqueSlug } from '../support/api.js';

/** How long a slow server takes to answer (milliseconds): longer than anyone needs to type the next field. */
const SLOW_ANSWER = 1000;

test('anAddressTypedInTheSidePanelChangesOnEveryPageThatShowsIt', async ({ page: browserPage, request }) => {
    const made = [];
    const pages = [];
    // a contact box shows the main address unless it names another — the website needs one
    if ((await loadAddresses()).length === 0) {
        made.push((await createAddress({ name: 'E2E Hauptadresse', city: 'Musterstadt' })).id);
    }
    const branch = await createAddress({ name: 'E2E Zweigstelle', street: 'Altweg 1', postalCode: '12345', city: 'Musterstadt', phone: '+49 1' });
    made.push(branch.id);
    try {
        const box = (id) => [{ type: 'contact-box', id, data: { heading: { de: 'So finden Sie uns' }, address: branch.id } }];
        const first = await createPageWith(uniqueSlug('e2e-adresse'), { de: { title: 'E2E Zweigstelle Eins' } }, box('c1'));
        pages.push(first.id);
        const second = await createPageWith(uniqueSlug('e2e-adresse'), { de: { title: 'E2E Zweigstelle Zwei' } }, box('c2'));
        pages.push(second.id);
        await publishPage(second.id);

        await browserPage.goto(`/admin/pages/${first.id}`);
        const frame = browserPage.frameLocator('.cayu-editor__frame').locator('main');
        await expect(frame.getByText('Altweg 1')).toBeVisible();
        await frame.locator('[data-cayu-block="c1"]').hover();
        await frame.getByRole('button', { name: /Einstellungen/ }).click();
        const panel = browserPage.getByRole('complementary');
        await expect(panel.getByLabel('Welche Adresse diese Kontakt-Box zeigt')).toHaveValue(branch.id);
        // where it changes: both pages
        await expect(panel.getByText(/E2E Zweigstelle Eins/)).toContainText('E2E Zweigstelle Zwei');

        const street = panel.getByLabel('Straße und Hausnummer');
        await expect(street).toHaveValue('Altweg 1');
        // a slow server: the next field is changed while the street is still being saved — both stay
        await browserPage.route(`**/api/admin/addresses/${branch.id}`, async (route) => {
            await new Promise(resolve => { setTimeout(resolve, SLOW_ANSWER); });
            await route.continue();
        });
        await street.fill('Neuweg 2');
        await street.press('Tab');
        const phone = panel.getByRole('textbox', { name: 'Telefon' });
        await phone.fill('+49 2');
        await phone.press('Tab');
        await expect.poll(async () => (await loadAddresses()).find(address => address.id === branch.id)).toMatchObject({ street: 'Neuweg 2', phone: '+49 2' });
        await browserPage.unroute(`**/api/admin/addresses/${branch.id}`);
        await expect(frame.getByText('Neuweg 2')).toBeVisible();
        // the other page is online with it at once — without publishing it again
        const online = await (await request.get(`/${second.translations.de.slug}/`)).text();
        expect(online).toContain('Neuweg 2');
        expect(online).not.toContain('Altweg 1');

        // checked like everywhere: no phone number, nothing saved
        await phone.fill('keine Nummer');
        await phone.press('Tab');
        await expect(browserPage.getByRole('alert')).toBeVisible();
        expect((await loadAddresses()).find(address => address.id === branch.id).phone).toBe('+49 2');

        // a new one, right here: this box shows it, the cursor is in its name
        const before = (await loadAddresses()).length;
        await panel.getByRole('button', { name: 'Neue Adresse' }).click();
        await expect.poll(async () => (await loadAddresses()).length).toBe(before + 1);
        const created = (await loadAddresses()).at(-1);
        made.push(created.id);
        await expect.poll(async () => (await loadPage(first.id)).content.blocks[0].data.address).toBe(created.id);
        const name = panel.getByLabel('Name', { exact: true });
        await expect(name).toBeFocused();
        await name.fill('E2E Neue Stelle');
        await name.press('Tab');
        await expect.poll(async () => (await loadAddresses()).find(address => address.id === created.id).name).toBe('E2E Neue Stelle');

        // shown nowhere else: it may go — the box shows the main address again
        await panel.getByRole('button', { name: 'Adresse löschen' }).click();
        await browserPage.getByRole('alertdialog', { name: 'Adresse löschen?' }).getByRole('button', { name: 'Adresse löschen' }).click();
        await expect.poll(async () => (await loadAddresses()).some(address => address.id === created.id)).toBe(false);
        made.splice(made.indexOf(created.id), 1);
        expect((await loadPage(first.id)).content.blocks[0].data.address).toBeUndefined();

        // the branch is still shown on the other page: it stays
        await panel.getByLabel('Welche Adresse diese Kontakt-Box zeigt').selectOption(branch.id);
        await expect.poll(async () => (await loadPage(first.id)).content.blocks[0].data.address).toBe(branch.id);
        await panel.getByRole('button', { name: 'Adresse löschen' }).click();
        await expect(browserPage.getByRole('alert')).toContainText('E2E Zweigstelle Zwei');
        expect((await loadAddresses()).some(address => address.id === branch.id)).toBe(true);
    } finally {
        for (const id of pages) {
            await deletePage(id);
        }
        // the last one made first: a main address made here goes after the others
        for (const id of made.reverse()) {
            await deleteAddress(id);
        }
    }
});

test('aButtonCallsThePhoneOfTheWebsiteAndFollowsItWhenItChanges', async ({ page: browserPage, request }) => {
    // the main address with a phone — the website's own if it has one (given back afterwards), else one made here
    const addresses = await loadAddresses();
    const main = addresses.find(address => address.main);
    const kept = main ? { ...main } : null;
    const mainId = main ? main.id : (await createAddress({ name: 'E2E Hauptadresse' })).id;
    const values = (phone) => ({ ...(kept ?? { name: 'E2E Hauptadresse' }), phone });
    await saveAddress(mainId, values('030 111'));
    let page = null;
    try {
        page = await createPageWith(uniqueSlug('e2e-anrufen'), { de: { title: 'E2E Anrufen' } },
            [{ type: 'button', id: 'b1', data: { label: { de: 'Anrufen' } } }]);
        await browserPage.goto(`/admin/pages/${page.id}`);
        const frame = browserPage.frameLocator('.cayu-editor__frame').locator('main');
        await frame.locator('[data-cayu-block="b1"]').hover();
        await frame.getByRole('button', { name: /Einstellungen/ }).click();
        const panel = browserPage.getByRole('complementary');
        await panel.getByRole('button', { name: 'Ziel wählen' }).click();
        const dialog = browserPage.getByRole('dialog', { name: 'Wohin führt der Link?' });
        await dialog.getByText('Telefon', { exact: true }).click();
        // the website's own number is chosen first, with what it is now
        await expect(dialog.getByRole('radio', { name: 'Telefon der Website' })).toBeChecked();
        await expect(dialog.getByText(/Jetzt: 030 111/)).toBeVisible();
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect.poll(async () => (await loadPage(page.id)).content.blocks[0].data.link).toBe('site:phone');
        await expect(panel.getByText('Anrufen: Telefon der Website')).toBeVisible();
        await expect(frame.getByRole('link', { name: 'Anrufen' })).toHaveAttribute('href', 'tel:+4930111');

        // online, and after the number of the website changed: the new one — without publishing again
        await publishPage(page.id);
        await saveAddress(mainId, values('040 222'));
        const online = await (await request.get(`/${page.translations.de.slug}/`)).text();
        expect(online).toContain('href="tel:+4940222"');
        expect(online).not.toContain('site:phone');
    } finally {
        if (page) {
            await deletePage(page.id);
        }
        if (kept) {
            await saveAddress(mainId, kept);
        } else {
            await deleteAddress(mainId);
        }
    }
});
