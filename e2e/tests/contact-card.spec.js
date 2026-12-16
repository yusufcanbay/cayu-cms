/*
 * Ticket #48: a contact box with "QR-Code zeigen" has two buttons under its address — the QR code opens large in a window (no script, closed
 * with its button, Esc or a click beside it), "Als Datei" downloads the card as text/vcard. The test brings its own address and page.
 */
import { test, expect } from '@playwright/test';
import { createAddress, createPageWith, deleteAddress, deletePage, publishPage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

test('theQrCodeOpensLargeInAWindowAndTheCardIsSaved', async ({ page: browserPage, request }) => {
    const name = `E2E Praxis ${Math.random().toString(36).slice(2, 7)}`;
    const address = await createAddress({ name, street: 'Altweg 1', postalCode: '12345', city: 'Musterstadt', phone: '+49 30 123456', email: 'info@example.org' });
    // the opening hours of the same page go into the card as its note
    const box = [{ type: 'contact-box', id: 'q1', data: { heading: { de: 'Kontakt' }, address: address.id }, options: { showQr: true } },
        { type: 'opening-hours', id: 'o1', data: { days: [{ day: 'mon', from: '08:00', to: '12:00' }] }, options: {} }];
    const page = await createPageWith(uniqueSlug('e2e-qr'), { de: { title: 'E2E QR-Code' } }, box);
    try {
        await publishPage(page.id);
        await browserPage.goto(`/${page.translations.de.slug}/`);

        const window = browserPage.getByRole('dialog', { name });
        await expect(window).toBeHidden();
        await browserPage.getByRole('button', { name: 'Mit dem Handy (QR-Code)' }).click();
        await expect(window).toBeVisible();
        await expect(window.getByRole('img', { name: `QR-Code: Kontakt von ${name} speichern` })).toBeVisible();
        expect(await violations(browserPage)).toEqual([]);
        await window.getByRole('button', { name: 'QR-Code schließen' }).click();
        await expect(window).toBeHidden();
        await browserPage.getByRole('button', { name: 'Mit dem Handy (QR-Code)' }).click();
        await browserPage.keyboard.press('Escape');
        await expect(window).toBeHidden();
        await expect(browserPage.locator('script')).toHaveCount(0);

        // the card, as a phone gets it when the button is pressed: text/vcard (Caddy), with the address's data
        const save = browserPage.getByRole('group', { name: 'Kontakt in Ihr Adressbuch übernehmen:' }).getByRole('button', { name: 'Als Datei' });
        const [fetched] = await Promise.all([browserPage.waitForResponse((response) => response.url().includes('/vcard/')), save.click()]);
        const card = await request.get(fetched.url());
        expect(card.headers()['content-type']).toContain('text/vcard');
        const text = await card.text();
        expect(text).toContain(`FN:${name}`);
        expect(text).toContain('EMAIL;TYPE=INTERNET:info@example.org');
        // a long line goes on on the next, starting with a space (RFC 2425 section 5.8.1)
        expect(text.replaceAll('\r\n ', '')).toContain('NOTE:Öffnungszeiten: Montag 08:00–12:00');
        expect(await violations(browserPage)).toEqual([]);
    } finally {
        await deletePage(page.id);
        await deleteAddress(address.id);
    }
});
