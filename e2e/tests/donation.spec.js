/*
 * Ticket #54: the bank account for donations — on the website with a QR code for banking apps and a button that copies the IBAN; in the editor a
 * wrong IBAN is said and not stored, and the QR code never shows an account other than the typed one. The test brings its own page.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, loadPage, publishPage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

// the usual German example, no real account
const IBAN = 'DE02 1203 0000 0000 2020 51';
const DONATION = { type: 'donation', id: 'd1', data: { heading: { de: 'Spenden' }, holder: 'Förderverein Muster', iban: IBAN, purpose: 'Spende' }, options: {} };

/** Replaces the clipboard of the browser: not every browser lets a test read the real one. */
function clipboard(works) {
    const writeText = async (text) => {
        if (!works) {
            throw new Error('not allowed');
        }
        window.copiedText = text;
    };
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
}

test('theIbanIsCopiedAndTheCodeIsNamed', async ({ page: browserPage }) => {
    const page = await createPageWith(uniqueSlug('e2e-spenden'), { de: { title: 'E2E Spenden' } }, [DONATION]);
    try {
        await publishPage(page.id);
        await browserPage.addInitScript(clipboard, true);
        await browserPage.goto(`/${page.translations.de.slug}/`);

        await expect(browserPage.getByRole('img', { name: 'QR-Code: Überweisung an Förderverein Muster' })).toBeVisible();
        await browserPage.getByRole('button', { name: 'IBAN kopieren' }).click();
        await expect(browserPage.getByRole('status')).toHaveText('IBAN kopiert');
        expect(await browserPage.evaluate(() => window.copiedText)).toBe(IBAN);
        expect(await violations(browserPage)).toEqual([]);
    } finally {
        await deletePage(page.id);
    }
});

test('whenCopyingFailsThePageSaysSo', async ({ page: browserPage }) => {
    const page = await createPageWith(uniqueSlug('e2e-spenden-nein'), { de: { title: 'E2E Spenden' } }, [DONATION]);
    try {
        await publishPage(page.id);
        await browserPage.addInitScript(clipboard, false);
        await browserPage.goto(`/${page.translations.de.slug}/`);
        await browserPage.getByRole('button', { name: 'IBAN kopieren' }).click();
        await expect(browserPage.getByRole('status')).toContainText('nicht geklappt');
    } finally {
        await deletePage(page.id);
    }
});

test('withoutJavaScriptTheAccountIsThereAndNoButton', async ({ browser }) => {
    const page = await createPageWith(uniqueSlug('e2e-spenden-ohne'), { de: { title: 'E2E Spenden' } }, [DONATION]);
    const context = await browser.newContext({ javaScriptEnabled: false });
    try {
        await publishPage(page.id);
        const browserPage = await context.newPage();
        await browserPage.goto(`/${page.translations.de.slug}/`);
        await expect(browserPage.getByText(IBAN)).toBeVisible();
        await expect(browserPage.locator('[data-copy]')).toBeHidden();
    } finally {
        await context.close();
        await deletePage(page.id);
    }
});

test('theEditorRefusesAWrongIbanAndNeverShowsTheCodeOfAnotherAccount', async ({ page: browserPage }) => {
    const page = await createPageWith(uniqueSlug('e2e-spenden-editor'), { de: { title: 'E2E Spenden' } }, [DONATION]);
    const stored = async () => (await loadPage(page.id)).content.blocks[0].data;
    try {
        await browserPage.goto(`/admin/pages/${page.id}`);
        const frame = browserPage.frameLocator('.cayu-editor__frame');
        const code = frame.getByRole('img', { name: 'QR-Code: Überweisung an Förderverein Muster' });
        await expect(code).toBeVisible();

        // the heading is not part of the code
        await frame.getByRole('textbox', { name: 'Überschrift' }).fill('Helfen Sie mit');
        await expect.poll(async () => (await stored()).heading.de).toBe('Helfen Sie mit');
        await expect(code).toBeVisible();

        const iban = frame.getByRole('textbox', { name: 'IBAN' });
        await iban.fill('DE02 1203 0000 0000 2020 52');
        await expect(iban).toHaveAttribute('aria-invalid', 'true');
        await expect(code).toHaveCount(0);
        await expect(frame.getByText('Der QR-Code wird beim Speichern neu gemacht.')).toBeVisible();

        await iban.fill('de89 3704 0044 0532 0130 00');
        await expect(iban).toHaveAttribute('aria-invalid', 'false');
        // never the wrong one in between: it is stored only now, without spaces
        await expect.poll(async () => (await stored()).iban).toBe('DE89370400440532013000');

        await browserPage.reload();
        await expect(code).toBeVisible();
        await expect(iban).toHaveText('DE89 3704 0044 0532 0130 00');
    } finally {
        await deletePage(page.id);
    }
});
