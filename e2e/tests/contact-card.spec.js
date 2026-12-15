/*
 * Ticket #48: a contact box with "QR-Code zeigen" has two buttons under its address — the QR code opens large in a window (no script, closed
 * with its button, Esc or a click beside it), "Kontakt speichern" downloads the card as text/vcard. The test brings its own address and page.
 */
import { test, expect } from '@playwright/test';
import { createAddress, createPageWith, deleteAddress, deletePage, publishPage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

test('theQrCodeOpensLargeInAWindowAndTheCardIsSaved', async ({ page: browserPage, request }) => {
    const name = `E2E Praxis ${Math.random().toString(36).slice(2, 7)}`;
    const address = await createAddress({ name, street: 'Altweg 1', postalCode: '12345', city: 'Musterstadt', phone: '+49 30 123456', email: 'info@example.org' });
    const box = [{ type: 'contact-box', id: 'q1', data: { heading: { de: 'Kontakt' }, address: address.id }, options: { showQr: true } }];
    const page = await createPageWith(uniqueSlug('e2e-qr'), { de: { title: 'E2E QR-Code' } }, box);
    try {
        await publishPage(page.id);
        await browserPage.goto(`/${page.translations.de.slug}/`);

        const window = browserPage.getByRole('dialog', { name });
        await expect(window).toBeHidden();
        await browserPage.getByRole('button', { name: 'QR-Code zum Scannen' }).click();
        await expect(window).toBeVisible();
        await expect(window.getByRole('img', { name: `QR-Code: Kontakt von ${name} speichern` })).toBeVisible();
        expect(await violations(browserPage)).toEqual([]);
        await window.getByRole('button', { name: 'QR-Code schließen' }).click();
        await expect(window).toBeHidden();
        await browserPage.getByRole('button', { name: 'QR-Code zum Scannen' }).click();
        await browserPage.keyboard.press('Escape');
        await expect(window).toBeHidden();
        await expect(browserPage.locator('script')).toHaveCount(0);

        // the card, as a phone gets it: text/vcard (Caddy), with the address's data
        const href = await browserPage.getByRole('link', { name: 'Kontakt speichern' }).getAttribute('href');
        const card = await request.get(href);
        expect(card.headers()['content-type']).toContain('text/vcard');
        const text = await card.text();
        expect(text).toContain(`FN:${name}`);
        expect(text).toContain('EMAIL;TYPE=INTERNET:info@example.org');
        expect(await violations(browserPage)).toEqual([]);
    } finally {
        await deletePage(page.id);
        await deleteAddress(address.id);
    }
});
