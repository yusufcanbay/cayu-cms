/*
 * Wave-2 components (team, FAQ, quote, gallery, divider) on the website and in the editor: work without JavaScript,
 * accessible (axe-core), editable in the page.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, loadPage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';
import { violations } from '../support/axe.js';

let page;
let media = [];

test.beforeEach(async () => {
    media = [
        await uploadMedia('e2e-garten.png', png(1200, 900, [40, 140, 60]), { de: 'Garten der Praxis' }),
        await uploadMedia('e2e-flur.png', png(1200, 900, [200, 120, 40])),
    ];
    page = await createPageWith(uniqueSlug('e2e-welle2'), { de: { title: 'Welle 2' } }, [
        { type: 'team', id: 'team', data: { heading: { de: 'Unser Team' }, members: [
            { name: 'Dr. Anna Muster', role: { de: 'Fachärztin' }, image: media[0].id },
            { name: 'Ben Beispiel', role: { de: 'Praxismanagement' } }] } },
        { type: 'divider', id: 'line' },
        { type: 'faq', id: 'faq', data: { heading: { de: 'Häufige Fragen' }, items: [
            { question: { de: 'Brauche ich einen Termin?' }, answer: { de: 'Ja, bitte rufen Sie vorher an.' } },
            { question: { de: 'Gibt es Parkplätze?' }, answer: { de: 'Direkt vor dem Haus.' } }] } },
        { type: 'quote', id: 'quote', data: { text: { de: 'Sehr freundlich.' },
            author: { de: 'Maria K.' }, rating: 5 }, options: { background: 'accent' } },
        { type: 'gallery', id: 'gallery', data: { heading: { de: 'Einblicke' }, images: [
            { image: media[0].id, caption: { de: 'Im Sommer' } }, { image: media[1].id, decorative: true }] } },
        { type: 'divider', id: 'space', options: { style: 'space', spacing: 'large' } },
    ]);
});

test.afterEach(async () => {
    await deletePage(page.id);
    for (const medium of media) {
        await deleteMedia(medium.id);
    }
});

test('websiteShowsWave2ComponentsAccessiblyWithoutJavaScript', async ({ page: browserPage }) => {
    await publishPage(page.id);
    await browserPage.goto(`/${page.translations.de.slug}/`);

    await expect(browserPage.getByRole('heading', { level: 3, name: 'Dr. Anna Muster' })).toBeVisible();
    await expect(browserPage.getByRole('img', { name: 'Garten der Praxis' }).first()).toBeVisible();

    // FAQ: closed at first, opens on click — native <details>
    const answer = browserPage.getByText('Ja, bitte rufen Sie vorher an.');
    await expect(answer).toBeHidden();
    await browserPage.getByText('Brauche ich einen Termin?').click();
    await expect(answer).toBeVisible();

    await expect(browserPage.getByText('5 von 5 Sternen')).toHaveCount(1);
    await expect(browserPage.locator('blockquote')).toContainText('Sehr freundlich.');

    // gallery: every image opens large in a window with a close button, also the decorative one (alt="")
    await expect(browserPage.locator('.cayu-gallery__link')).toHaveCount(2);
    await browserPage.getByRole('button', { name: 'Garten der Praxis' }).click();
    const zoom = browserPage.getByRole('dialog', { name: 'Garten der Praxis' });
    await expect(zoom).toBeVisible();
    expect(await violations(browserPage)).toEqual([]);
    await zoom.getByRole('button', { name: 'Bild schließen' }).click();
    await expect(zoom).toBeHidden();
    await browserPage.getByRole('button', { name: 'Bild in voller Größe öffnen' }).click();
    await expect(browserPage.getByRole('dialog', { name: 'Bild in voller Größe' })).toBeVisible();
    await browserPage.keyboard.press('Escape');
    await expect(browserPage.getByRole('dialog', { name: 'Bild in voller Größe' })).toBeHidden();
    await expect(browserPage.locator('script')).toHaveCount(0);

    expect(await violations(browserPage)).toEqual([]);

});

test('faqIsOpenInTheEditorAndQuestionsCanBeTyped', async ({ page: browserPage }) => {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const answer = frame.getByRole('textbox', { name: 'Antwort' }).first();
    await expect(answer).toBeVisible();

    const question = frame.getByRole('textbox', { name: 'Frage' }).first();
    await question.click();
    // caret to the end of the text — the End key scrolls the page on macOS instead
    await question.evaluate((element) => element.ownerDocument.getSelection().selectAllChildren(element));
    await question.evaluate((element) => element.ownerDocument.getSelection().collapseToEnd());
    await question.pressSequentially(' Und wie lange vorher?');
    await expect(browserPage.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();
    // typing (also spaces) must not close the entry
    await expect(answer).toBeVisible();
    expect((await loadPage(page.id)).content.blocks[2].data.items[0].question.de).toBe('Brauche ich einen Termin? Und wie lange vorher?');

    expect(await violations(browserPage)).toEqual([]);
});
