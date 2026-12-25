/*
 * Form builder (as in Praxisflow): fields from the palette, steps, conditions, drag and drop — and on the website the
 * steps one after another and fields only when they apply; without JavaScript everything below each other.
 */
import { test, expect } from '@playwright/test';
import { createForm, createPageWith, deleteForm, deletePage, loadPage, publishPage, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';

test.use({ reducedMotion: 'reduce' });

test('formIsBuiltWithStepsAndConditions', async ({ page, request }) => {
    const name = `E2E Anmeldung ${uniqueSlug('f')}`;
    await page.goto('/admin/forms');
    // a new form opens at once: where its answers go is chosen in it — now or later
    await page.getByRole('button', { name: 'Neues Formular' }).click();
    await expect(page.getByRole('heading', { level: 1, name: /Kontakt/ })).toBeVisible();
    const formId = page.url().split('/').pop();
    const settings = page.getByRole('complementary', { name: 'Einstellungen' });

    try {
        // no address and no endpoint yet: the field says so (saving still works, publishing a page with it does not)
        const recipient = settings.getByLabel('Empfänger (E-Mail)');
        await expect(recipient).toHaveAttribute('aria-invalid', 'true');
        await recipient.fill('verein@example.org');
        await expect(recipient).not.toHaveAttribute('aria-invalid', 'true');
        await settings.getByLabel('Name', { exact: true }).fill(name);

        // a choice from the palette, with two answers
        await page.getByRole('group', { name: 'Feld hinzufügen' }).getByRole('button', { name: 'Auswahl' }).click();
        await settings.getByLabel(/^Beschriftung/).fill('Mitgliedsart');
        await settings.getByLabel('Möglichkeit 1', { exact: true }).fill('Einzel');
        await settings.getByLabel('Möglichkeit 2', { exact: true }).fill('Familie');

        // dragged to the top of the step
        const fields = page.getByRole('list', { name: 'Felder dieses Schritts' }).getByRole('listitem');
        await fields.nth(4).locator('.pf-preview-field__drag').dragTo(fields.nth(0));
        await expect(fields.nth(0)).toContainText('Mitgliedsart');

        // a second step, with a field only for families
        await page.getByRole('button', { name: 'Schritt hinzufügen' }).click();
        await settings.getByLabel(/^Überschrift des Schritts/).fill('Familienmitglieder');
        await page.getByRole('group', { name: 'Feld hinzufügen' }).getByRole('button', { name: 'Text', exact: true }).click();
        await settings.getByLabel(/^Beschriftung/).fill('Namen der Familienmitglieder');
        await settings.getByLabel('Nur wenn …').check();
        await settings.getByLabel('Feld', { exact: true }).selectOption({ label: 'Mitgliedsart' });
        await settings.getByLabel('Antwort').selectOption({ label: 'Familie' });
        await expect(page.getByRole('button', { name: /Nur wenn Mitgliedsart ist Familie/ })).toBeVisible();

        expect(await violations(page)).toEqual([]);
        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByRole('status').filter({ hasText: 'Das Formular ist gespeichert' })).toBeVisible();

        const saved = await (await request.get(`/api/admin/forms/${formId}`)).json();
        expect(saved.name).toBe(name);
        expect(saved.definition.steps.map(step => step.fields.map(field => field.type)))
            .toEqual([['select', 'text', 'email', 'textarea', 'consent'], ['text']]);
        expect(saved.definition.steps[1].title).toEqual({ de: 'Familienmitglieder' });
        expect(saved.definition.steps[1].fields[0].condition)
            .toEqual({ field: saved.definition.steps[0].fields[0].id, type: 'equals', value: 'option-2' });
    } finally {
        await deleteForm(formId);
    }
});

test('noteIsFormattedAndACheckboxLinksAPage', async ({ page, request }) => {
    const form = await createForm({ name: `E2E Hinweis ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { steps: [{ id: 's1', fields: [{ id: 'name', type: 'text', label: { de: 'Name' }, required: true }] }] } });
    const target = await createPageWith(uniqueSlug('e2e-kurse'), { de: { title: 'E2E Kurse' } }, []);
    try {
        await page.goto(`/admin/forms/${form.id}`);
        const settings = page.getByRole('complementary', { name: 'Einstellungen' });
        const palette = page.getByRole('group', { name: 'Feld hinzufügen' });

        // a note: the same small editor as in the page editor
        await palette.getByRole('button', { name: 'Hinweistext' }).click();
        const note = settings.getByRole('textbox', { name: /^Text/ });
        await note.click();
        await note.press('ControlOrMeta+a');
        await note.press('Delete');
        await note.press('Control+b');
        await note.pressSequentially('Wichtig');
        await note.press('Control+b');
        await note.pressSequentially(': bitte vorher lesen.');
        await expect(settings.getByRole('toolbar', { name: 'Formatierung' }).getByRole('button', { name: /^Fett/ }))
            .toHaveAttribute('aria-pressed', 'false');

        // a checkbox with a link to a page
        await palette.getByRole('button', { name: 'Ankreuzfeld' }).click();
        await settings.getByLabel(/^Beschriftung/).fill('Ich akzeptiere die');
        await settings.getByLabel('Seite', { exact: true }).selectOption(target.id);
        await settings.getByLabel(/^Link-Text/).fill('Teilnahmebedingungen');
        // with a help text below (formatted, the label stays short)
        const hint = settings.getByRole('textbox', { name: /^Hilfetext/ });
        await hint.click();
        await hint.pressSequentially('Gilt für alle Kurse.');
        await expect(page.getByRole('list', { name: 'Felder dieses Schritts' }).getByText('Gilt für alle Kurse.')).toBeVisible();
        // a link in it leads to a page of the website, chosen like everywhere else — its title becomes the text
        await hint.pressSequentially(' Mehr unter ');
        await hint.press('Control+k');
        const dialog = page.getByRole('dialog', { name: 'Wohin führt der Link?' });
        await dialog.getByText('Seite dieser Website').click();
        await dialog.getByLabel('Seite', { exact: true }).selectOption({ label: `E2E Kurse (/${target.translations.de.slug}/)` });
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(hint.getByRole('link', { name: 'E2E Kurse' })).toBeVisible();

        expect(await violations(page)).toEqual([]);
        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByRole('status').filter({ hasText: 'Das Formular ist gespeichert' })).toBeVisible();
        const fields = (await (await request.get(`/api/admin/forms/${form.id}`)).json()).definition.steps[0].fields;
        expect(fields[1].label.de).toMatch(/^(<p>)?<(b|strong)>Wichtig<\/(b|strong)>: bitte vorher lesen\.(<\/p>)?$/);
        expect(fields[2]).toMatchObject({ type: 'checkbox', linkLabel: { de: 'Teilnahmebedingungen' } });
        expect(fields[2].linkPageId).toBe(target.id);
        expect(fields[2].hint.de).toContain('Gilt für alle Kurse.');
        expect(fields[2].hint.de).toContain(`<a href="page:${target.id}" rel="noopener">E2E Kurse</a>`);
    } finally {
        await deleteForm(form.id);
        await deletePage(target.id);
    }
});

test.describe('on the website', () => {
    let form;
    let page;

    test.beforeEach(async ({ browserName }) => {
        form = await createForm({ name: `E2E Schritte ${browserName}`, recipientEmail: 'e2e@example.org', definition: { steps: [
            { id: 'anliegen', title: { de: 'Ihr Anliegen' }, fields: [
                { id: 'topic', type: 'select', label: { de: 'Worum geht es?' }, required: true, options: [
                    { value: 'termin', label: { de: 'Termin' } }, { value: 'frage', label: { de: 'Frage' } }] },
                { id: 'date', type: 'date', label: { de: 'Wunschtermin' }, required: true,
                    condition: { field: 'topic', type: 'equals', value: 'termin' } }] },
            { id: 'kontakt', title: { de: 'Ihre Kontaktdaten' }, fields: [
                { id: 'email', type: 'email', label: { de: 'E-Mail' }, required: true, autocomplete: 'email',
                    hint: { de: '<p>Nur für die <a href="/">Antwort</a>.</p>' } },
                { id: 'consent', type: 'consent' }] }] } });
        page = await createPageWith(uniqueSlug(`e2e-schritte-${browserName}`), { de: { title: 'Terminanfrage' } },
            [{ type: 'form', id: 'f1', data: { form: form.id } }]);
        await publishPage(page.id);
    });

    test.afterEach(async () => {
        await deletePage(page.id);
        await deleteForm(form.id);
    });

    test('stepsComeOneAfterAnotherAndFieldsOnlyWhenTheyApply', async ({ page: browser }) => {
        await browser.goto(`/${page.translations.de.slug}/`);
        await expect(browser.getByText('Schritt 1 von 2')).toBeVisible();
        await expect(browser.getByRole('heading', { name: 'Ihre Kontaktdaten' })).toBeHidden();
        // the date only for an appointment
        await expect(browser.getByLabel(/Wunschtermin/)).toBeHidden();
        await browser.getByLabel(/Worum geht es/).selectOption('termin');
        await expect(browser.getByLabel(/Wunschtermin/)).toBeVisible();
        // a required field stops the next step
        await browser.getByRole('button', { name: 'Weiter' }).click();
        await expect(browser.getByText('Schritt 1 von 2')).toBeVisible();
        await browser.getByLabel(/Wunschtermin/).fill('2026-11-03');
        await browser.getByRole('button', { name: 'Weiter' }).click();
        await expect(browser.getByText('Schritt 2 von 2')).toBeVisible();
        await expect(browser.getByRole('heading', { name: 'Ihre Kontaktdaten' })).toBeFocused();
        // the help text describes the field, its link works
        await expect(browser.getByLabel(/E-Mail/)).toHaveAccessibleDescription('Nur für die Antwort.');
        await expect(browser.getByRole('link', { name: 'Antwort' })).toBeVisible();
        expect(await violations(browser)).toEqual([]);

        await browser.getByLabel(/E-Mail/).fill('anna@example.org');
        await browser.getByLabel(/Ich bin einverstanden/).check();
        await browser.getByRole('button', { name: 'Absenden' }).click();
        await expect(browser.getByRole('heading', { level: 1, name: 'Vielen Dank!' })).toBeVisible();
    });

    test.describe('without JavaScript', () => {
        test.use({ javaScriptEnabled: false });

        test('allStepsAndFieldsAreShownBelowEachOther', async ({ page: browser }) => {
            await browser.goto(`/${page.translations.de.slug}/`);
            await expect(browser.getByRole('heading', { name: 'Ihr Anliegen' })).toBeVisible();
            await expect(browser.getByRole('heading', { name: 'Ihre Kontaktdaten' })).toBeVisible();
            await expect(browser.getByLabel(/Wunschtermin/)).toBeVisible();
            await expect(browser.getByRole('button', { name: 'Weiter' })).toHaveCount(0);
        });
    });
});

test('theConsentIsAFieldOnlyOnceAndPublishingWithoutItAsksFirst', async ({ page: browser }) => {
    const form = await createForm({ name: `E2E Ohne Einwilligung ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Ihr Name' } }] } });
    const page = await createPageWith(uniqueSlug('e2e-ohne-einwilligung'), { de: { title: 'Ohne Einwilligung' } },
        [{ type: 'form', id: 'f1', data: { form: form.id } }]);
    try {
        // publishing the page asks first, cancelling keeps it off the website
        await browser.goto(`/admin/pages/${page.id}`);
        await browser.getByRole('button', { name: 'Veröffentlichen' }).click();
        const warning = browser.getByRole('alertdialog', { name: 'Ohne Einwilligung zum Datenschutz?' });
        await expect(warning).toContainText(form.name);
        await warning.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(browser.getByText(/^Veröffentlicht: /)).toHaveCount(0);

        // publishing anyway stays possible (the accessibility check may ask too, when the AI check is set up)
        await browser.getByRole('button', { name: 'Veröffentlichen' }).click();
        await warning.getByRole('button', { name: 'Trotzdem veröffentlichen' }).click();
        const check = browser.getByRole('dialog', { name: 'Bevor die Seite online geht' });
        const published = browser.getByText(/^Veröffentlicht: /);
        await expect(published.or(check)).toBeVisible();
        if (await check.isVisible()) {
            await check.getByRole('button', { name: 'Trotzdem veröffentlichen' }).click();
        }
        await expect(published).toBeVisible();

        // in the builder: the preview says it is missing; its own group adds it at the end of the last step, then leads to it
        await browser.goto(`/admin/forms/${form.id}`);
        const privacy = browser.getByRole('group', { name: 'Datenschutz' });
        const consent = privacy.getByRole('button', { name: /Einwilligung Datenschutz/ });
        await expect(browser.getByText('Dieses Formular fragt nicht nach der Einwilligung zum Datenschutz.')).toBeVisible();
        await expect(consent).not.toContainText('im Formular');
        await consent.click();
        await expect(consent).toContainText('im Formular');
        await expect(browser.getByText('Dieses Formular fragt nicht nach der Einwilligung zum Datenschutz.')).toHaveCount(0);
        const fields = browser.getByRole('list', { name: 'Felder dieses Schritts' }).getByRole('listitem');
        await expect(fields).toHaveCount(2);
        await expect(fields.nth(1)).toContainText('Ich bin einverstanden');
        // clicked again: chosen, not added twice
        await browser.getByRole('list', { name: 'Felder dieses Schritts' }).getByRole('button', { name: /Ihr Name/ }).click();
        await consent.click();
        await expect(fields).toHaveCount(2);
        await expect(browser.getByRole('complementary', { name: 'Einstellungen' }).getByText('Immer Pflicht und immer sichtbar')).toBeVisible();
        const settings = browser.getByRole('complementary', { name: 'Einstellungen' });
        // always required: no switch for it, no condition
        await expect(settings.getByLabel('Pflichtfeld')).toHaveCount(0);
        await expect(settings.getByLabel('Nur wenn …')).toHaveCount(0);
        expect(await violations(browser)).toEqual([]);
    } finally {
        await deletePage(page.id);
        await deleteForm(form.id);
    }
});

test('answersCanGoToAnEndpointWhoseAddressIsChecked', async ({ page }) => {
    const form = await createForm({ name: `E2E Zustellung ${uniqueSlug('z')}`, recipientEmail: 'praxis@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Name' }, required: true }] } });
    try {
        await page.goto(`/admin/forms/${form.id}`);
        const delivery = page.getByRole('group', { name: 'Zustellung' });
        await expect(delivery.getByRole('radio', { name: 'Per E-Mail' })).toBeChecked();
        await delivery.getByText('An einen Endpunkt (REST)').click();

        // unencrypted, or into the server's own network: refused with a reason
        const url = delivery.getByLabel('Adresse des Endpunkts');
        await url.fill('http://praxisflow.example.org/eingang');
        await delivery.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(delivery.getByRole('alert')).toHaveText('Bitte eine verschlüsselte Adresse (https://…) — sonst lesen andere mit.');
        await url.fill('https://127.0.0.1/eingang');
        await delivery.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(delivery.getByRole('alert')).toContainText('Diese Adresse liegt im eigenen Netz des Servers.');
        // an endpoint that wants a sign-in: an API key in the header the provider names
        await delivery.getByLabel('Anmeldung am Endpunkt').selectOption({ label: 'API-Schlüssel' });
        await expect(delivery.getByLabel('Name der Kopfzeile')).toHaveValue('X-API-Key');
        await expect(delivery.getByLabel('Schlüssel', { exact: true })).toHaveAttribute('type', 'password');
        expect(await violations(page)).toEqual([]);

        // back to mail: applies at once
        await delivery.getByText('Per E-Mail', { exact: true }).click();
        await expect(delivery.getByRole('radio', { name: 'Per E-Mail' })).toBeChecked();
        await expect(delivery.getByLabel('Adresse des Endpunkts')).toHaveCount(0);
    } finally {
        await deleteForm(form.id);
    }
});

test('oneFormServesSeveralPurposesTheTargetChosenBelowTheFormInThePage', async ({ page }) => {
    const form = await createForm({ name: `E2E Ziele ${uniqueSlug('z')}`, recipientEmail: 'praxis@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Name' }, required: true }] } });
    let usedOn = null;
    try {
        // a target besides the form's own recipient
        await page.goto(`/admin/forms/${form.id}`);
        const targets = page.getByRole('region', { name: 'Weitere Ziele' });
        await targets.getByRole('button', { name: '+ Ziel hinzufügen' }).click();
        const draft = targets.getByRole('form', { name: 'Neues Ziel' });
        await draft.getByLabel('Name des Ziels').fill('Praxis Süd');
        await draft.getByLabel('Empfänger (E-Mail)').fill('sued@example.org');
        await draft.getByRole('button', { name: 'Anlegen' }).click();
        await expect(targets.getByRole('form', { name: 'Praxis Süd' })).toBeVisible();
        expect(await violations(page)).toEqual([]);

        // the page chooses it below the form
        usedOn = await createPageWith(uniqueSlug('e2e-ziel'), { de: { title: 'Ziel' } }, [{ type: 'form', id: 'f1', data: { form: form.id } }]);
        await page.goto(`/admin/pages/${usedOn.id}`);
        const choice = page.frameLocator('.cayu-editor__frame').getByLabel('Antworten gehen an');
        await expect(choice).toHaveValue('');
        await choice.selectOption({ label: 'Praxis Süd' });
        await expect.poll(async () => (await loadPage(usedOn.id)).content.blocks[0].data.target ?? null).not.toBeNull();

        // in use: the form says so instead of removing it
        await page.goto(`/admin/forms/${form.id}`);
        await targets.getByRole('form', { name: 'Praxis Süd' }).getByRole('button', { name: 'Entfernen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Entfernen' }).click();
        await expect(targets.getByRole('alert')).toHaveText('Eine Seite schickt die Antworten noch an dieses Ziel. Wählen Sie dort erst ein anderes.');
    } finally {
        if (usedOn) {
            await deletePage(usedOn.id);
        }
        await deleteForm(form.id);
    }
});

test('aConditionThatNoLongerFitsGoesAndTheFormCanStillBeSaved', async ({ page, request }) => {
    const form = await createForm({ name: `E2E Bedingung ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { steps: [{ id: 's1', fields: [
            { id: 'anliegen', type: 'select', label: { de: 'Anliegen' }, options: [{ value: 'termin', label: { de: 'Termin' } }, { value: 'frage', label: { de: 'Frage' } }] },
            { id: 'tag', type: 'date', label: { de: 'Wunschtag' }, condition: { field: 'anliegen', type: 'equals', value: 'termin' } }] }] } });
    const settings = page.getByRole('complementary', { name: 'Einstellungen' });
    const fields = page.getByRole('list', { name: 'Felder dieses Schritts' }).getByRole('listitem');

    try {
        await page.goto(`/admin/forms/${form.id}`);
        await expect(fields.nth(1)).toContainText('Nur wenn Anliegen ist Termin');
        // the choice the date looks at becomes a text field
        await fields.first().click();
        await settings.getByLabel('Art', { exact: true }).selectOption({ label: 'Text' });
        await expect(page.getByRole('status').filter({ hasText: 'Jetzt immer sichtbar: Wunschtag.' })).toBeVisible();
        await expect(fields.nth(1)).not.toContainText('Nur wenn');
        expect(await violations(page)).toEqual([]);

        // its settings open as usual, and the server takes the form
        await fields.nth(1).click();
        await expect(settings.getByLabel('Immer sichtbar')).toBeChecked();
        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByRole('status').filter({ hasText: 'Das Formular ist gespeichert' })).toBeVisible();
        const saved = await (await request.get(`/api/admin/forms/${form.id}`)).json();
        expect(saved.definition.steps[0].fields.map(field => [field.type, field.condition])).toEqual([['text', undefined], ['date', undefined]]);
    } finally {
        await deleteForm(form.id);
    }
});

test('leavingTheBuilderWithChangesNotSavedAsksFirst', async ({ page }) => {
    const form = await createForm({ name: `E2E Verlassen ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Ihr Name' } }] } });
    const settings = page.getByRole('complementary', { name: 'Einstellungen' });
    const recipient = settings.getByLabel('Empfänger (E-Mail)').first();
    const back = page.getByRole('link', { name: 'Zurück zu den Formularen' });
    const question = page.getByRole('alertdialog', { name: 'Änderungen verwerfen?' });

    try {
        await page.goto(`/admin/forms/${form.id}`);
        await recipient.fill('neu@example.org');

        // no: still here, with what was typed
        await back.click();
        await question.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(page).toHaveURL(new RegExp(`/admin/forms/${form.id}$`));
        await expect(recipient).toHaveValue('neu@example.org');

        // a target begun stays while a field is looked at
        await settings.getByRole('button', { name: 'Ziel hinzufügen' }).click();
        await settings.locator('#cayu-ft-new-name').fill('Praxis Süd');
        await page.getByRole('list', { name: 'Felder dieses Schritts' }).getByRole('listitem').first().click();
        await expect(settings.locator('#cayu-ft-new-name')).toHaveCount(0);
        await page.getByRole('button', { name: 'Formular', exact: true }).click();
        await expect(settings.locator('#cayu-ft-new-name')).toHaveValue('Praxis Süd');

        // yes: gone, and the form is as it was
        await back.click();
        await question.getByRole('button', { name: 'Verlassen' }).click();
        await expect(page).toHaveURL(/\/admin\/forms$/);
        await page.goto(`/admin/forms/${form.id}`);
        await expect(recipient).toHaveValue('e2e@example.org');
    } finally {
        await deleteForm(form.id);
    }
});

test('sideColumnsOfTheBuilderAreMadeWiderAndKeepTheirWidth', async ({ page }) => {
    const form = await createForm({ name: `E2E Spalten ${uniqueSlug('f')}`, recipientEmail: 'e2e@example.org',
        definition: { fields: [{ id: 'name', type: 'text', label: { de: 'Ihr Name' } }] } });
    const palette = page.locator('.pf-wysiwyg__palette');
    const width = async () => Math.round((await palette.boundingBox()).width);

    try {
        // wide enough that the preview in the middle leaves the column room to grow
        await page.setViewportSize({ width: 1600, height: 900 });
        await page.goto(`/admin/forms/${form.id}`);
        const handle = page.getByRole('separator', { name: 'Breite der Feld-Liste ändern' });
        await handle.focus();
        await handle.press('Home');
        const standard = await width();

        // arrow keys: 16 px per press
        await handle.press('ArrowRight');
        await handle.press('ArrowRight');
        await expect.poll(width).toBe(standard + 32);

        // the width stays after reloading the builder
        await page.reload();
        await expect.poll(width).toBe(standard + 32);

        // Home: back to the standard width
        await handle.focus();
        await handle.press('Home');
        await expect.poll(width).toBe(standard);
    } finally {
        await deleteForm(form.id);
    }
});
