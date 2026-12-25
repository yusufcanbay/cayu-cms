import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * Forms with steps, used with the Enter key. The real script on a page of its own, the markup as themes/basis/blocks/form.html writes it —
 * form-builder.spec.js fills in such a form on the published website.
 */

const SCRIPT = readFileSync(new URL('../../services/core/src/main/resources/site-assets/forms.js', import.meta.url), 'utf8');
const field = (label, input) => `<div class="cayu-form__field"><label>${label} ${input}</label></div>`;
const FORM = `<!doctype html><html lang="de"><head><title>Formular</title></head><body>
    <form class="cayu-form" method="post" action="/sent" data-form data-next="Weiter" data-back="Zurück" data-progress="Schritt %step% von %count%">
        <div class="cayu-form__step" data-form-step>${field('Name', '<input name="name" type="text" required>')}</div>
        <div class="cayu-form__step" data-form-step>${field('E-Mail', '<input name="email" type="email" required>')}</div>
        <div class="cayu-form__end" data-form-end><button type="submit">Absenden</button></div>
    </form>
    <script src="/forms.js"></script></body></html>`;

let sent;

test.beforeEach(async ({ page }) => {
    sent = [];
    await page.route('http://form.test/**', (route) => {
        const { pathname } = new URL(route.request().url());
        if (pathname === '/forms.js') {
            return route.fulfill({ contentType: 'text/javascript', body: SCRIPT });
        }
        if (pathname === '/sent') {
            sent.push(route.request().postData());
            return route.fulfill({ contentType: 'text/html; charset=utf-8', body: '<h1>Danke</h1>' });
        }
        return route.fulfill({ contentType: 'text/html; charset=utf-8', body: FORM });
    });
    await page.goto('http://form.test/');
});

test('enterGoesOnToTheNextStepAndSendsInTheLastOne', async ({ page }) => {
    await page.getByLabel('Name').fill('Anna');
    await page.getByLabel('Name').press('Enter');
    await expect(page.getByText('Schritt 2 von 2')).toBeVisible();
    expect(sent).toEqual([]);
    await page.getByLabel('E-Mail').fill('anna@example.org');
    await page.getByLabel('E-Mail').press('Enter');
    await expect(page.getByRole('heading', { name: 'Danke' })).toBeVisible();
    expect(sent).toEqual(['name=Anna&email=anna%40example.org']);
});

test('enterStopsAtAnAnswerThatIsMissingOrWrong', async ({ page }) => {
    await page.getByLabel('Name').press('Enter');
    await expect(page.getByText('Schritt 1 von 2')).toBeVisible();
    await expect(page.getByLabel('Name')).toBeFocused();
    await page.getByLabel('Name').fill('Anna');
    await page.getByRole('button', { name: 'Weiter' }).click();
    // in the last step too, with Enter and with the button
    await page.getByLabel('E-Mail').fill('keine Adresse');
    await page.getByLabel('E-Mail').press('Enter');
    await page.getByRole('button', { name: 'Absenden' }).click();
    await expect(page.getByLabel('E-Mail')).toBeFocused();
    await expect(page.getByText('Schritt 2 von 2')).toBeVisible();
    expect(sent).toEqual([]);
});
