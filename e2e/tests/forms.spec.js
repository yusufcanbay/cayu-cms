/*
 * Forms: built in the admin, sent by visitors (also without JavaScript), and the result pages.
 */
import { test, expect } from '@playwright/test';
import { pageWithForm, removePageWithForm } from '../support/api.js';

let setup;

test.beforeEach(async ({ browserName }) => {
    setup = await pageWithForm(`e2e-form-${browserName}`);
});

test.afterEach(async () => {
    await removePageWithForm(setup);
});

test('formIsSentAndShowsTheThankYouPage', async ({ page }) => {
    await page.goto(`/${setup.slug}/`);
    const form = page.locator('form.cayu-form');
    await form.getByLabel('Ihr Name').fill('Anna Beispiel');
    await form.getByLabel('E-Mail').fill('anna@example.org');
    await form.getByLabel('Anliegen').selectOption('termin');
    await form.getByLabel('Nachricht').fill('Ich hätte gern einen Termin.');
    await form.getByLabel(/Ich bin einverstanden/).check();
    await form.getByRole('button', { name: 'Absenden' }).click();

    await expect(page).toHaveURL(/\/form\/[0-9a-f-]+\/sent\/$/);
    await expect(page.getByRole('heading', { level: 1, name: 'Vielen Dank!' })).toBeVisible();
    await expect(page.getByText('Danke vom Test!')).toBeVisible();
});

test('requiredFieldsAreCheckedByTheBrowserFirst', async ({ page }) => {
    await page.goto(`/${setup.slug}/`);
    await page.locator('form.cayu-form').getByRole('button', { name: 'Absenden' }).click();
    // still on the page: the browser stopped the empty form
    await expect(page).toHaveURL(new RegExp(`/${setup.slug}/$`));
    expect(await page.locator('form.cayu-form input[name="name"]').evaluate(input => input.validity.valueMissing)).toBe(true);
});

test('formWorksWithoutJavaScriptAndInEnglish', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ javaScriptEnabled: false, baseURL });
    const page = await context.newPage();
    await page.goto(`/en/${setup.slug}-en/`);
    const form = page.locator('form.cayu-form');
    await form.getByLabel('Your name').fill('Anna');
    await form.getByLabel('Email').fill('anna@example.org');
    await form.getByLabel('Subject').selectOption('termin');
    await form.getByLabel('Message').fill('Hello');
    await form.getByLabel(/I agree/).check();
    await form.getByRole('button', { name: 'Send' }).click();
    await expect(page).toHaveURL(/\/en\/form\/[0-9a-f-]+\/sent\/$/);
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');
    await context.close();
});

test('formIsBuiltInTheAdmin', async ({ page }) => {
    await page.goto('/admin/forms');
    await page.getByRole('button', { name: 'Neues Formular' }).click();
    const dialog = page.getByRole('dialog', { name: 'Neues Formular' });
    await dialog.getByLabel('Empfänger (E-Mail)').fill('verein@example.org');
    await dialog.getByRole('button', { name: 'Anlegen' }).click();

    await expect(page.getByRole('heading', { level: 1, name: 'Kontakt' })).toBeVisible();
    await page.getByLabel('Name', { exact: true }).fill(`E2E Anmeldung ${Date.now()}`);
    await page.getByRole('button', { name: 'Feld hinzufügen' }).click();
    const field = page.getByRole('listitem').filter({ hasText: 'Feld 4' });
    await field.getByLabel('Art').selectOption('select');
    await field.getByLabel('Beschriftung DE').first().fill('Mitgliedsart');
    await field.getByLabel('Möglichkeit 1 DE').fill('Einzel');
    await field.getByRole('button', { name: 'Möglichkeit hinzufügen' }).click();
    await field.getByLabel('Möglichkeit 2 DE').fill('Familie');
    await page.getByRole('button', { name: 'Speichern' }).click();
    await expect(page.getByText('Das Formular ist gespeichert — auch auf der Website.')).toBeVisible();

    await page.getByRole('button', { name: 'Löschen' }).first().click();
    await page.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
    await expect(page).toHaveURL(/\/admin\/forms$/);
});
