/*
 * The admin without a mouse, enlarged and with the contrast mode of Windows: the keyboard stays in an open dialog, menus follow the arrow keys, the
 * focus can be seen with forced colours, and the form builder stays usable at 200 % zoom.
 */
import { test, expect } from '@playwright/test';
import { createForm, deleteForm, uniqueSlug } from '../support/api.js';

/** More than the dialog for a new page has fields and buttons: enough to walk round it. */
const TAB_PRESSES = 40;
/** A laptop with 1280 × 720 zoomed to 200 % shows the page as if the window were this small. */
const ZOOMED = { width: 640, height: 360 };

test('theKeyboardStaysInAnOpenDialog', async ({ page }) => {
    await page.goto('/admin/pages');
    const opener = page.getByRole('button', { name: 'Neue Seite' });
    await opener.click();
    const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
    await expect(dialog.getByLabel('Titel')).toBeFocused();
    for (let press = 0; press < TAB_PRESSES; press++) {
        await page.keyboard.press('Tab');
        // between the last and the first the browser itself may have the focus (its address bar), but nothing behind the dialog
        const outside = await page.evaluate(() => {
            const focused = document.activeElement;
            return focused !== document.body && !document.querySelector('[role="dialog"]').contains(focused) ? focused.outerHTML.slice(0, 200) : null;
        });
        expect(outside).toBeNull();
    }
    await dialog.getByLabel('Titel').focus();
    await page.keyboard.press('Escape');
    await expect(dialog).toHaveCount(0);
    await expect(opener).toBeFocused();
});

test('aMenuOfTheTopBarFollowsTheArrowKeys', async ({ page }) => {
    await page.goto('/admin/pages');
    const trigger = page.locator('cayu-lang-select .pf-menu-trigger');
    await trigger.focus();
    await page.keyboard.press('Enter');
    await expect(page.getByRole('menuitemradio', { name: 'Deutsch' })).toBeFocused();
    await page.keyboard.press('ArrowDown');
    await expect(page.getByRole('menuitemradio', { name: 'English' })).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(page.getByRole('menu')).toHaveCount(0);
    await expect(trigger).toBeFocused();
});

test('theFormBuilderIsUsableAtTwiceTheSize', async ({ page }) => {
    const form = await createForm({ name: `E2E Zoom ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Ihr Name' } }] } });
    try {
        await page.setViewportSize(ZOOMED);
        await page.goto(`/admin/forms/${form.id}`);
        const recipient = page.getByLabel('Empfänger');
        await expect(recipient).toBeVisible();
        // the whole field, not cut off at the side: measured before anything scrolls (the test browser also scrolls where a person cannot)
        const { x, width } = await recipient.boundingBox();
        expect(x + width).toBeLessThanOrEqual(ZOOMED.width);
        await page.locator('.pf-palette__btn').first().click();
        await expect(page.locator('cayu-field-settings')).toBeVisible();
        const sideways = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
        expect(sideways).toBe(0);
    } finally {
        await deleteForm(form.id);
    }
});

test.describe('with forced colours', () => {
    test.use({ forcedColors: 'active' });

    test('theFocusOfATextFieldCanBeSeen', async ({ page }) => {
        await page.goto('/admin/settings');
        const name = page.getByLabel('Name der Website');
        await name.focus();
        await expect(name).toHaveCSS('outline-style', 'solid');
        // forced colours paint even a transparent outline
        const colour = await name.evaluate(element => getComputedStyle(element).outlineColor);
        expect(colour).not.toBe('rgba(0, 0, 0, 0)');
    });
});
