/*
 * Forms: built in the admin, sent by visitors (also without JavaScript), and the result pages.
 */
import { test, expect } from '@playwright/test';
import { pageWithForm, removePageWithForm } from '../support/api.js';

/** The longest answer a form can allow — sent, a Chinese letter takes nine bytes: 90 KB through Caddy to core. */
const LONGEST = 10_000;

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

test('theLongestAnswerArrivesInChineseToo', async ({ request, baseURL }) => {
    const form = await (await request.get(`/api/admin/forms/${setup.form.id}`)).json();
    form.definition.steps[0].fields.find(field => field.id === 'message').maxLength = LONGEST;
    expect((await request.put(`/api/admin/forms/${setup.form.id}`, { data: form })).ok()).toBe(true);
    const answer = await request.post(`/api/form/${setup.form.id}`, {
        headers: { Origin: new URL(baseURL).origin }, maxRedirects: 0,
        form: { view: 'de', name: 'Anna', email: 'anna@example.org', subject: 'termin', message: '語'.repeat(LONGEST), consent: 'on' },
    });
    expect(answer.status()).toBe(303);
    expect(answer.headers().location).toMatch(/\/sent\/$/);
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


test('formIsOpenedFromThePageAndLeadsBackThere', async ({ page }) => {
    const created = await pageWithForm('e2e-form-bearbeiten');
    try {
        await page.goto(`/admin/pages/${created.page.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.getByRole('button', { name: 'Formular bearbeiten' }).click();
        await expect(page).toHaveURL(new RegExp(`/admin/forms/${created.form.id}\\?page=${created.page.id}$`));

        // the way back leads to the page, not to the list of forms
        await page.getByRole('link', { name: 'Zurück zur Seite' }).click();
        await expect(page).toHaveURL(new RegExp(`/admin/pages/${created.page.id}$`));
        await expect(page.frameLocator('.cayu-editor__frame').getByRole('button', { name: 'Formular bearbeiten' })).toBeVisible();
    } finally {
        await removePageWithForm(created);
    }
});
