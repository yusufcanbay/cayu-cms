/*
 * Editor: texts typed directly in the page, view switch with missing texts, components inserted/moved/dragged/deleted,
 * side panel, publishing — each test on its own page.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, loadPage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';

const HERO = { type: 'hero', id: 'hero', data: { heading: { de: 'Hallo Welt' } } };
const HOURS = { type: 'opening-hours', id: 'hours', data: { days: [{ day: 'mon', from: '08:00', to: '12:00' }] } };

/** Where in a text the click goes: past its middle, so the cursor cannot land at the beginning by chance. */
const CLICK_AT = 0.6;
/** How long a slow server takes to answer (milliseconds): longer than anyone needs to click on. */
const SLOW_ANSWER = 1500;

let page;

test.afterEach(async () => {
    if (page) {
        await deletePage(page.id);
        page = null;
    }
});

async function openEditor(browserPage, translations, blocks) {
    page = await createPageWith(uniqueSlug('e2e-editor'), translations, blocks);
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('[data-cayu-block]').first()).toBeVisible();
    return frame;
}

async function saved(browserPage) {
    await expect(browserPage.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();
}

test('aClickIntoTextInsideALinkPutsTheCursorThere', async ({ page: browserPage }) => {
    // the name of the website sits in the link to the start page: Firefox put the cursor at the beginning, wherever one clicked
    const frame = await openEditor(browserPage, { de: { title: 'Cursor' } }, [HERO]);
    const name = frame.locator('.cayu-header__name');
    const box = await name.boundingBox();
    await name.click({ position: { x: box.width * CLICK_AT, y: box.height / 2 } });
    const offset = await name.evaluate(element => element.ownerDocument.getSelection().anchorOffset);
    expect(offset).toBeGreaterThan(0);
});

test('changesSincePublishingAreDiscardedAfterAsking', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Verwerfen' } }, [HERO]);
    await publishPage(page.id);
    await browserPage.reload();
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    const discard = browserPage.getByRole('button', { name: 'Änderungen verwerfen' });
    // nothing changed since publishing: nothing to discard
    await expect(heading).toHaveText('Hallo Welt');
    await expect(discard).toHaveCount(0);

    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' und mehr');
    await saved(browserPage);
    await discard.click();
    const dialog = browserPage.getByRole('alertdialog', { name: 'Änderungen verwerfen?' });
    await dialog.getByRole('button', { name: 'Änderungen verwerfen' }).click();
    await expect(heading).toHaveText('Hallo Welt');
    await expect(discard).toHaveCount(0);
    await expect.poll(async () => (await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt');
});

test('textTypedInThePageIsSavedAutomatically', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO]);

    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' und Hallo Musterstadt');
    await saved(browserPage);

    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt und Hallo Musterstadt');
});

test('editingGoesOnAfterPublishingWithoutReload', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO]);
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' eins');
    await saved(browserPage);
    await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
    await expect(browserPage.getByText(/^Veröffentlicht: /)).toBeVisible();

    // publishing gave the page a new version — the next save must not see a conflict
    await frame.getByRole('textbox', { name: 'Überschrift' }).click();
    await frame.getByRole('textbox', { name: 'Überschrift' }).press('End');
    await frame.getByRole('textbox', { name: 'Überschrift' }).pressSequentially(' zwei');
    await saved(browserPage);
    await expect(browserPage.getByText('Jemand anderes hat diese Seite gerade geändert')).toHaveCount(0);
    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt eins zwei');
});

test('englishViewShowsMissingTextsUntilTheyAreFilled', async ({ page: browserPage }) => {
    await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } }, [HERO]);
    const en = browserPage.getByRole('button', { name: /^EN/ });
    await expect(en).toContainText('1');

    await en.click();
    await expect(en).toHaveAttribute('aria-pressed', 'true');
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await expect(heading).toHaveClass(/cayu-missing/);

    await heading.click();
    await heading.pressSequentially('Hello world');
    await saved(browserPage);
    await expect(en).not.toContainText('1');
    expect((await loadPage(page.id)).content.blocks[0].data.heading).toEqual({ de: 'Hallo Welt', en: 'Hello world' });
});

test('switchingTheLanguageBackQuicklyShowsAndTakesTheRightOne', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } },
        [{ type: 'hero', id: 'hero', data: { heading: { de: 'Hallo Welt', en: 'Hello world' } } }]);
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    // the English preview is slow: it comes when German is already chosen again
    let englishSent;
    const english = new Promise(resolve => { englishSent = resolve; });
    await browserPage.route(/\/preview\?view=en/, async (route) => {
        await new Promise(resolve => { setTimeout(resolve, SLOW_ANSWER); });
        await route.continue();
        englishSent();
    });
    const chip = (name) => browserPage.getByRole('group', { name: 'Sprache der Seite' }).getByRole('button', { name });
    await chip(/^EN/).click();
    await expect(chip(/^EN/)).toHaveAttribute('aria-pressed', 'true');
    await chip(/^DE/).click();
    await english;
    await browserPage.waitForLoadState('networkidle');
    await expect(heading).toHaveText('Hallo Welt');

    await heading.click();
    await heading.press('End');
    await heading.pressSequentially('!');
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.heading).toEqual({ de: 'Hallo Welt!', en: 'Hello world' });
});

test('aPreviewThatCannotBeLoadedIsSaid', async ({ page: browserPage }) => {
    await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } }, [HERO]);
    await browserPage.route(/\/preview\?view=en/, (route) => route.abort());
    await browserPage.getByRole('button', { name: /^EN/ }).click();
    await expect(browserPage.getByRole('alert')).toBeVisible();
});

/** CaYu's own components in the insert dialog — the entries of components/index.json (22 since the donation block). */
const OWN_COMPONENTS = 22;

test('insertDialogShowsEveryComponentWithASketchByGroup', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO]);

    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: 'Baustein unter Hero einfügen' }).click();
    const dialog = browserPage.getByRole('dialog', { name: 'Baustein einfügen' });
    // CaYu's own groups; with the frame for other programs on, blocks of a shop may follow under "Erweiterungen" (extension-blocks.spec)
    const own = dialog.locator('.cayu-add-block__group').filter({ hasNot: browserPage.locator('#cayu-add-group-extensions') });
    await expect(own.getByRole('heading', { level: 3 })).toHaveText(['Text', 'Bilder und Medien', 'Hervorheben',
        'Personen und Beiträge', 'Kontakt und Anfahrt']);
    await expect(dialog.getByRole('region', { name: 'Personen und Beiträge' }).getByRole('button')).toHaveCount(3);
    // every component drawn, none with the empty frame of an unknown one
    await expect(own.locator('.cayu-add-block__choice')).toHaveCount(OWN_COMPONENTS);
    await expect(own.locator('.cayu-add-block__choice svg.cayu-sketch')).toHaveCount(OWN_COMPONENTS);
    await expect(dialog.locator('.cayu-sketch--none')).toHaveCount(0);
    await browserPage.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
});

test('dialogsOpenedInThePageTakeTheFocusSoTheKeyboardWorksInThem', async ({ page: browserPage }) => {
    // Firefox keeps the focus in the editor frame unless the window takes it back — then Escape and Tab go nowhere
    const frame = await openEditor(browserPage, { de: { title: 'Fokus' } }, [
        { type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' }, icon: 'stethoscope' }] } },
        HOURS,
        { type: 'image', id: 'image', data: {} },
        { type: 'faq', id: 'faq', data: { items: [{ question: { de: 'Parkplätze?' }, answer: { de: '<p>Ja.</p>' } }] } }]);
    const focusIsIn = (locator) => locator.evaluate(element => element.contains(document.activeElement));
    const opened = [
        [() => frame.locator('.cayu-card__icon').click(), browserPage.getByRole('dialog', { name: 'Symbol wählen' })],
        [() => frame.locator('[data-cayu-item="days[0]"]').click(), browserPage.getByRole('dialog', { name: 'Öffnungszeit' })],
        [() => frame.locator('[data-cayu-block="image"]').getByRole('button', { name: 'Bild auswählen' }).click(), browserPage.getByRole('dialog', { name: 'Bild auswählen' })],
        [async () => {
            await frame.locator('[data-cayu-block="faq"] [data-cayu-entry="items[0]"]').hover();
            await frame.getByRole('button', { name: 'Frage 1 entfernen' }).click();
        }, browserPage.getByRole('alertdialog')],
    ];
    for (const [open, dialog] of opened) {
        await open();
        await expect(dialog).toBeVisible();
        await expect.poll(() => focusIsIn(dialog)).toBe(true);
        await browserPage.keyboard.press('Escape');
        await expect(dialog).toBeHidden();
    }

    // the settings of a component beside the page: the focus goes to their heading
    await frame.locator('[data-cayu-block="cards"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Kacheln' }).click();
    await expect(browserPage.locator('.cayu-editor__panel h2')).toBeFocused();
});

test('publishSaysWhetherThePageIsOnline', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Online?' } }, [HERO, HOURS]);
    // opening hours are edited in the page: a ⚙ only because the test website has easy language ("show in") — never an empty panel
    // only the page: the footer below has an hours block and toolbars of its own (#45)
    await frame.locator('main [data-cayu-block="hours"]').hover();
    await frame.locator('main').getByRole('button', { name: 'Einstellungen von Öffnungszeiten' }).click();
    await expect(browserPage.getByRole('complementary', { name: 'Einstellungen' }).getByLabel('Zeigen in')).toBeVisible();
    await browserPage.getByRole('button', { name: 'Einstellungen schließen' }).click();

    // a draft, online, changed again: the button says which — not by its colour alone
    const publish = browserPage.locator('.cayu-editor__bar').getByRole('button', { name: /^(Veröffentlichen|Änderungen veröffentlichen|Ist online)$/ });
    await expect(publish).toHaveText('Veröffentlichen');
    await expect(publish).toHaveClass(/pf-btn--warning/);
    await publish.click();
    await expect(publish).toHaveText('Ist online');
    await expect(publish).toHaveClass(/pf-btn--success/);
    const heading = frame.getByRole('textbox', { name: 'Überschrift' }).first();
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially('!');
    await saved(browserPage);
    await expect(publish).toHaveText('Änderungen veröffentlichen');
    await expect(publish).toHaveClass(/pf-btn--warning/);
});

test('aCardLinksToAPageNotOnlineYet', async ({ page: browserPage }) => {
    const target = await createPageWith(uniqueSlug('e2e-entwurf'), { de: { title: 'E2E Entwurf' } }, []);
    try {
        const frame = await openEditor(browserPage, { de: { title: 'Link auf Entwurf' } },
            [{ type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' } }] } }]);
        const dialog = browserPage.getByRole('dialog', { name: 'Wohin führt der Link?' });
        const cards = frame.locator('[data-cayu-block="cards"]');
        await cards.getByRole('button', { name: 'Link hinzufügen' }).click();
        // back and forth between the kinds: the page shown in the list is the one chosen
        await dialog.getByText('Telefon', { exact: true }).click();
        await dialog.getByText('Seite dieser Website').click();
        await dialog.getByLabel('Seite', { exact: true }).selectOption({ label: `E2E Entwurf (/${target.translations.de.slug}/)` });
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(dialog).toBeHidden();
        await expect.poll(async () => (await loadPage(page.id)).content.blocks[0].data.items[0].link).toBe(`page:${target.id}`);
        // the page is a draft: in the editor the link is there all the same
        await expect(cards.getByRole('button', { name: 'Ziel des Links ändern' })).toBeVisible();
    } finally {
        await deletePage(target.id);
    }
});

test('linkTargetIsChosenBesideTheButtonAndTheCard', async ({ page: browserPage, request }) => {
    const target = await createPageWith(uniqueSlug('e2e-ziel'), { de: { title: 'E2E Ziel' } }, []);
    try {
        await publishPage(target.id);
        const frame = await openEditor(browserPage, { de: { title: 'Links' } }, [
            { type: 'button', id: 'button', data: { label: { de: 'Anrufen' }, link: 'tel:+49301234' } },
            { type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' } }] } }]);
        const blocks = async () => (await loadPage(page.id)).content.blocks;
        const dialog = browserPage.getByRole('dialog', { name: 'Wohin führt der Link?' });

        // the button: its phone number is shown, a page of the website is chosen from the list instead
        await frame.locator('[data-cayu-block="button"]').getByRole('button', { name: 'Ziel des Links ändern' }).click();
        await expect(dialog.getByRole('radio', { name: 'Telefon', exact: true })).toBeChecked();
        // a number of its own, not the website's
        await expect(dialog.getByRole('radio', { name: 'Andere Nummer' })).toBeChecked();
        await expect(dialog.getByLabel('Telefonnummer')).toHaveValue('+49301234');
        await dialog.getByText('Seite dieser Website').click();
        await dialog.getByLabel('Seite', { exact: true }).selectOption({ label: `E2E Ziel (/${target.translations.de.slug}/)` });
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(dialog).toBeHidden();
        await expect.poll(async () => (await blocks())[0].data.link).toBe(`page:${target.id}`);
        // a button needs a target: it cannot be removed
        await frame.locator('[data-cayu-block="button"]').getByRole('button', { name: 'Ziel des Links ändern' }).click();
        await expect(dialog.getByRole('button', { name: 'Link entfernen' })).toHaveCount(0);
        await browserPage.keyboard.press('Escape');

        // the card has no link yet: one is added right there, a typo in the address is pointed out
        await frame.locator('[data-cayu-block="cards"]').getByRole('button', { name: 'Link hinzufügen' }).click();
        await dialog.getByText('Andere Website').click();
        await dialog.getByLabel('Adresse der Website').fill('beispiel');
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(dialog.getByText('Bitte eine Adresse wie www.beispiel.de eingeben.')).toBeVisible();
        await expect(dialog.getByLabel('Adresse der Website')).toBeFocused();
        await dialog.getByLabel('Adresse der Website').fill('www.example.org');
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect.poll(async () => (await blocks())[1].data.items[0].link).toBe('https://www.example.org');

        // removed again: the card shows "add a link"
        await frame.locator('[data-cayu-block="cards"]').getByRole('button', { name: 'Ziel des Links ändern' }).click();
        await dialog.getByRole('button', { name: 'Link entfernen' }).click();
        await expect.poll(async () => (await blocks())[1].data.items[0].link ?? null).toBeNull();
        await expect(frame.locator('[data-cayu-block="cards"]').getByRole('button', { name: 'Link hinzufügen' })).toBeVisible();

        // on the website the page link is the page's address
        await publishPage(page.id);
        const html = await (await request.get(`/${page.translations.de.slug}/`)).text();
        expect(html).toContain(`href="/${target.translations.de.slug}/"`);
        expect(html).not.toContain('page:');
    } finally {
        await deletePage(target.id);
    }
});

test('componentsAreInsertedMovedAndDeleted', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO, HOURS]);

    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: 'Baustein unter Hero einfügen' }).click();
    await browserPage.getByRole('dialog', { name: 'Baustein einfügen' }).getByRole('button', { name: /^Überschrift/ }).click();
    await saved(browserPage);
    let blocks = (await loadPage(page.id)).content.blocks;
    expect(blocks.map(block => block.type)).toEqual(['hero', 'heading', 'opening-hours']);

    const newId = blocks[1].id;
    await frame.locator(`main [data-cayu-block="${newId}"]`).hover();
    await frame.getByRole('button', { name: 'Überschrift nach unten' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks.map(block => block.type)).toEqual(['hero', 'opening-hours', 'heading']);

    await frame.locator(`main [data-cayu-block="${newId}"]`).hover();
    // a drawn bin, the same in every browser — not a symbol of a font
    const remove = frame.getByRole('button', { name: 'Überschrift löschen' });
    await expect(remove.locator('svg.ti-trash')).toBeVisible();
    await remove.click();
    await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Löschen' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks.map(block => block.type)).toEqual(['hero', 'opening-hours']);
});

/** Drags a component by its grip with real mouse steps — Playwright's dragTo starts no drag inside an iframe in Chromium. */
async function dragComponent(browserPage, frame, id, targetId, part) {
    await frame.locator(`main [data-cayu-block="${id}"]`).hover();
    const grip = await frame.locator(`main [data-cayu-block="${id}"] .cayu-edit-toolbar__grip`).boundingBox();
    const target = await frame.locator(`main [data-cayu-block="${targetId}"]`).boundingBox();
    await browserPage.mouse.move(grip.x + grip.width / 2, grip.y + grip.height / 2);
    await browserPage.mouse.down();
    await browserPage.mouse.move(grip.x + 20, grip.y + 20, { steps: 5 });
    await browserPage.mouse.move(target.x + target.width / 2, part === 'top' ? target.y + 4 : target.y + target.height - 4, { steps: 10 });
    await browserPage.mouse.up();
}

test('componentsAreDraggedToAnotherPlace', async ({ page: browserPage }) => {
    // all three components in view — the mouse drops only inside the preview
    await browserPage.setViewportSize({ width: 1280, height: 1100 });
    const heading = { type: 'heading', id: 'heading', data: { text: { de: 'Zwischentitel' } } };
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [HERO, HOURS, heading]);
    const order = async () => (await loadPage(page.id)).content.blocks.map(block => block.id);

    // lower half of the last component → after it
    await dragComponent(browserPage, frame, 'hero', 'heading', 'bottom');
    await expect.poll(order).toEqual(['hours', 'heading', 'hero']);
    // saved, but the preview is drawn anew afterwards: the next drag must hit the new one, not the old about to be replaced
    await expect(frame.locator('[data-cayu-block]').first()).toHaveAttribute('data-cayu-block', 'hours');

    // upper half of the first component → before it
    await dragComponent(browserPage, frame, 'heading', 'hours', 'top');
    await expect.poll(order).toEqual(['heading', 'hours', 'hero']);
    await expect(frame.locator('[data-cayu-block]').first()).toHaveAttribute('data-cayu-block', 'heading');
});

test('sidePanelChangesListEntriesAndAddsThem', async ({ page: browserPage }) => {
    // lists without their own way in the page (the changing pictures behind a hero) keep their entries in the side panel
    const hero = { type: 'hero', id: 'hero', data: { heading: { de: 'Hallo' }, slides: [{}] } };
    const frame = await openEditor(browserPage, { de: { title: 'Editor' } }, [hero]);

    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Hero' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    const slides = panel.locator('fieldset.cayu-panel__list');
    await expect(slides).toHaveCount(1);

    await slides.getByRole('textbox', { name: /^Bildbeschreibung/ }).fill('Wartezimmer');
    await slides.getByRole('textbox', { name: /^Bildbeschreibung/ }).blur();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.slides[0].alt).toEqual({ de: 'Wartezimmer' });

    await slides.getByRole('button', { name: 'Eintrag hinzufügen' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.slides).toHaveLength(2);
});

test('galleryPicturesAreAddedMovedAndRemovedRightInThePage', async ({ page: browserPage }) => {
    const secondName = uniqueSlug('e2e-galerie-2');
    const first = await uploadMedia(`${uniqueSlug('e2e-galerie-1')}.png`, png(600, 400, [200, 80, 80]), { de: 'Rot' });
    const second = await uploadMedia(`${secondName}.png`, png(600, 400, [80, 80, 200]), { de: 'Blau' });
    try {
        const frame = await openEditor(browserPage, { de: { title: 'Galerie' } }, [
            { type: 'gallery', id: 'gallery', data: { images: [{ image: first.id }] } }]);
        const images = async () => (await loadPage(page.id)).content.blocks[0].data.images.map(item => item.image);
        const gallery = frame.locator('[data-cayu-block="gallery"]');

        // a new picture is chosen right away — then its caption can be typed
        await gallery.getByRole('button', { name: 'Bild hinzufügen' }).click();
        const picker = browserPage.getByRole('dialog', { name: 'Bild auswählen' });
        await picker.getByRole('button', { name: new RegExp(secondName) }).click();
        await expect.poll(images).toEqual([first.id, second.id]);
        await expect(gallery.getByRole('textbox', { name: 'Bildunterschrift' }).nth(1)).toBeFocused();

        // cancelled: no empty picture
        await gallery.getByRole('button', { name: 'Bild hinzufügen' }).click();
        await browserPage.keyboard.press('Escape');
        await expect(picker).toBeHidden();
        expect(await images()).toEqual([first.id, second.id]);

        await gallery.locator('[data-cayu-entry="images[1]"]').hover();
        await gallery.getByRole('button', { name: 'Bild 2 nach vorn' }).click();
        await expect.poll(images).toEqual([second.id, first.id]);

        await gallery.locator('[data-cayu-entry="images[1]"]').hover();
        await gallery.getByRole('button', { name: 'Bild 2 entfernen' }).click();
        await expect(browserPage.getByRole('alertdialog', { name: 'Bild entfernen?' })).toBeVisible();
        await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Entfernen' }).click();
        await expect.poll(images).toEqual([second.id]);
    } finally {
        await deletePage(page.id);
        page = null;
        await deleteMedia(first.id);
        await deleteMedia(second.id);
    }
});

test('peopleAndCardsAreAddedMovedAndRemovedRightInThePage', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Team und Kacheln' } }, [
        { type: 'team', id: 'team', data: { members: [{ name: 'Anna' }] } },
        { type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' } }] } }]);
    const blocks = async () => (await loadPage(page.id)).content.blocks;
    const team = frame.locator('[data-cayu-block="team"]');

    // a new person: the cursor is in the name at once
    await team.getByRole('button', { name: 'Person hinzufügen' }).click();
    await expect(team.getByRole('textbox', { name: 'Name' }).nth(1)).toBeFocused();
    await browserPage.keyboard.type('Ben');
    await expect.poll(async () => (await blocks())[0].data.members.map(member => member.name)).toEqual(['Anna', 'Ben']);

    // side by side: earlier is to the left
    await team.locator('[data-cayu-entry="members[1]"]').hover();
    await team.getByRole('button', { name: 'Person 2 nach vorn' }).click();
    await expect.poll(async () => (await blocks())[0].data.members.map(member => member.name)).toEqual(['Ben', 'Anna']);

    // removed after asking — it has a name
    await team.locator('[data-cayu-entry="members[1]"]').hover();
    await team.getByRole('button', { name: 'Person 2 entfernen' }).click();
    await expect(browserPage.getByRole('alertdialog', { name: 'Person entfernen?' })).toBeVisible();
    await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Entfernen' }).click();
    await expect.poll(async () => (await blocks())[0].data.members.map(member => member.name)).toEqual(['Ben']);

    // the same for cards: a new one gets its title typed in the page
    const cards = frame.locator('[data-cayu-block="cards"]');
    await cards.getByRole('button', { name: 'Kachel hinzufügen' }).click();
    await expect(cards.getByRole('textbox', { name: 'Titel' }).nth(1)).toBeFocused();
    await browserPage.keyboard.type('Impfungen');
    await expect.poll(async () => (await blocks())[1].data.items.map(item => item.title?.de)).toEqual(['Vorsorge', 'Impfungen']);

    // the side panel repeats none of it — no photo, no link: nothing of the entries left to show there
    await cards.hover({ position: { x: 5, y: 5 } });
    await frame.getByRole('button', { name: 'Einstellungen von Kacheln' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await expect(panel.getByRole('heading', { name: 'Kacheln' })).toBeVisible();
    await expect(panel.getByRole('button', { name: 'Eintrag hinzufügen' })).toHaveCount(0);
    await expect(panel.getByRole('textbox', { name: /^Bildbeschreibung/ })).toHaveCount(0);
});

test('publishingFromTheEditorReportsTheLanguages', async ({ page: browserPage, request }) => {
    await openEditor(browserPage, { de: { title: 'Editor' }, en: { title: 'Editor EN' } }, [HERO]);
    await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();

    await expect(browserPage.getByText('Veröffentlicht: DE. Noch nicht: EN (1 Texte fehlen).')).toBeVisible();
    const slug = (await loadPage(page.id)).translations.de.slug;
    expect((await request.get(`/${slug}/`)).status()).toBe(200);
});

test('formattingBarAppearsInEveryRunningTextAndStaysInView', async ({ page: browserPage }) => {
    const long = Array.from({ length: 40 }, (unused, index) => `<p>Absatz ${index + 1}</p>`).join('');
    const frame = await openEditor(browserPage, { de: { title: 'Formatierung' } }, [HERO,
        { type: 'faq', id: 'faq', data: { items: [{ question: { de: 'Frage?' }, answer: { de: 'Antwort' } }] } },
        { type: 'text', id: 'long', data: { text: { de: long } } }]);
    const toolbar = frame.getByRole('toolbar', { name: 'Formatierung' });

    // not only in the text component: also e.g. in the answer of a FAQ
    await frame.getByText('Frage?').click();
    const answer = frame.getByRole('textbox', { name: 'Antwort' });
    await answer.click();
    await expect(toolbar).toBeVisible();
    await answer.press('End');
    await answer.press('Control+b');
    await answer.pressSequentially(' fett');
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[1].data.items[0].answer.de).toMatch(/<(b|strong)>\s?fett<\/(b|strong)>/);

    // the bar stands above the component, never over its text — from a known place: the FAQ in the middle of the view
    // (where the browser scrolled while typing varies; with the component's top out of view the bar rightly stays at
    // the top of the view instead), and the browser not holding the view in place by itself (scroll anchoring)
    await frame.locator('[data-cayu-block="faq"]').evaluate((element) => {
        element.ownerDocument.documentElement.style.overflowAnchor = 'none';
        element.scrollIntoView({ block: 'center' });
    });
    await answer.click({ position: { x: 300, y: 5 } });
    const aboveTheComponent = async () => {
        const component = await frame.locator('[data-cayu-block="faq"]').boundingBox();
        const bar = await toolbar.boundingBox();
        expect(bar.y + bar.height).toBeLessThanOrEqual(component.y);
        // horizontally over the click
        const text = await answer.boundingBox();
        expect(Math.abs(bar.x + bar.width / 2 - (text.x + 300))).toBeLessThan(2);
    };
    await expect(aboveTheComponent).toPass({ timeout: 3000 });

    // the page moves up under the open bar (like a font that loads late — it happened after a restart): the bar
    // moves along instead of covering the component
    const hero = frame.locator('[data-cayu-block="hero"]');
    await hero.evaluate((element) => { element.style.paddingBottom = '150px'; });
    await answer.click({ position: { x: 300, y: 5 } });
    await expect(aboveTheComponent).toPass({ timeout: 3000 });
    await hero.evaluate((element) => { element.style.paddingBottom = ''; });
    await expect(aboveTheComponent).toPass({ timeout: 3000 });

    // far down in a long text (its top scrolled away) it stays at the top of the view
    await frame.getByText('Absatz 30', { exact: true }).click({ position: { x: 30, y: 5 } });
    await expect(toolbar).toBeInViewport();
    const view = await browserPage.locator('.cayu-editor__frame').boundingBox();
    await expect(async () => {
        const bar = await toolbar.boundingBox();
        expect(bar.y - view.y).toBeLessThan(20);
    }).toPass({ timeout: 3000 });
});

test('questionsAreAddedMovedAndRemovedRightInTheFaq', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Fragen' } }, [{ type: 'faq', id: 'faq', data: { items: [
        { question: { de: 'Gibt es Parkplätze?' }, answer: { de: '<p>Ja.</p>' } }] } }]);
    const items = async () => (await loadPage(page.id)).content.blocks[0].data.items ?? [];

    // a new question below the list: the cursor is in it at once — question and answer typed right there
    await frame.getByRole('button', { name: 'Frage hinzufügen' }).click();
    const question = frame.getByRole('textbox', { name: 'Frage' }).nth(1);
    await expect(question).toBeFocused();
    await browserPage.keyboard.type('Brauche ich einen Termin?');
    await frame.getByRole('textbox', { name: 'Antwort' }).nth(1).click();
    await browserPage.keyboard.type('Ja, bitte vorher anrufen.');
    await expect.poll(async () => (await items()).map(item => item.question?.de)).toEqual(['Gibt es Parkplätze?', 'Brauche ich einen Termin?']);

    // moved up
    await frame.locator('[data-cayu-entry="items[1]"]').hover();
    await frame.getByRole('button', { name: 'Frage 2 nach oben' }).click();
    await expect.poll(async () => (await items()).map(item => item.question?.de)).toEqual(['Brauche ich einen Termin?', 'Gibt es Parkplätze?']);

    // removed — it has texts, so after asking
    await frame.locator('[data-cayu-entry="items[1]"]').hover();
    await frame.getByRole('button', { name: 'Frage 2 entfernen' }).click();
    await browserPage.getByRole('alertdialog').getByRole('button', { name: 'Entfernen' }).click();
    await expect.poll(async () => (await items()).map(item => item.question?.de)).toEqual(['Brauche ich einen Termin?']);

    // the questions are not repeated as a list in the side panel
    await frame.locator('[data-cayu-block="faq"]').hover();
    await frame.locator('main').getByRole('button', { name: /Einstellungen/ }).click();
    await expect(browserPage.getByRole('complementary').getByRole('button', { name: /Eintrag hinzufügen/ })).toHaveCount(0);
});

test('openingHoursAreEditedByClickingTheirRows', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Zeiten' } }, [{ type: 'opening-hours', id: 'h', data: { days: [
        { day: 'mon', from: '08:00', to: '12:00' }, { day: 'tue', from: '08:00', to: '12:00' }] } }]);
    const days = async () => (await loadPage(page.id)).content.blocks[0].data.days;
    const dialog = browserPage.getByRole('dialog', { name: 'Öffnungszeit' });
    // Closes the dialog and waits for the preview drawn anew after it: a click into the old one, about to be replaced, is lost. The old one is
    // marked, as a cancelled row changes nothing one could wait for; the button is there again once the new one can be edited.
    const close = async (how) => {
        await frame.locator('html').evaluate(root => root.setAttribute('data-before-closing', ''));
        await how();
        await expect(frame.locator('html[data-before-closing]')).toHaveCount(0);
        await expect(frame.getByRole('button', { name: 'Tag hinzufügen' })).toBeVisible();
    };
    const closeWith = (name) => close(() => dialog.getByRole('button', { name }).click());

    // a click on the row of Monday: its times in a small dialog
    await frame.locator('[data-cayu-item="days[0]"]').click();
    await expect(dialog.getByLabel('Tag', { exact: true })).toHaveValue('0');
    await dialog.getByLabel('Bis', { exact: true }).fill('13:00');
    await closeWith('Fertig');
    await expect.poll(async () => (await days())[0].to).toBe('13:00');
    await expect(frame.locator('[data-cayu-item="days[0]"]')).toContainText('13:00');

    // the keyboard: the pencil of the row
    await frame.getByRole('button', { name: /^Dienstag 08:00–12:00 bearbeiten$/ }).focus();
    await browserPage.keyboard.press('Enter');
    await dialog.getByLabel('Von (2. Zeit)').fill('15:00');
    await dialog.getByLabel('Bis (2. Zeit)').fill('18:00');
    await close(() => browserPage.keyboard.press('Escape'));
    await expect.poll(async () => (await days())[1]).toMatchObject({ from2: '15:00', to2: '18:00' });

    // a new day below the table
    await frame.getByRole('button', { name: 'Tag hinzufügen' }).click();
    await dialog.getByLabel('Tag', { exact: true }).selectOption({ label: 'Samstag' });
    await dialog.getByLabel('Von', { exact: true }).fill('09:00');
    await dialog.getByLabel('Bis', { exact: true }).fill('12:00');
    await closeWith('Fertig');
    await expect.poll(async () => (await days()).map(day => day.day)).toEqual(['mon', 'tue', 'sat']);
    // added and closed without anything: nothing added
    await frame.getByRole('button', { name: 'Tag hinzufügen' }).click();
    await closeWith('Fertig');
    await expect.poll(async () => (await days()).length).toBe(3);

    // changed, then "Cancel": the row as it was; a new day cancelled is not added
    await frame.locator('[data-cayu-item="days[0]"]').click();
    await dialog.getByLabel('Bis', { exact: true }).fill('19:00');
    await closeWith('Abbrechen');
    await expect(frame.locator('[data-cayu-item="days[0]"]')).toContainText('13:00');
    await frame.getByRole('button', { name: 'Tag hinzufügen' }).click();
    await dialog.getByLabel('Von', { exact: true }).fill('10:00');
    await closeWith('Abbrechen');
    await expect.poll(async () => (await days()).map(day => day.to)).toEqual(['13:00', '12:00', '12:00']);

    // and a row removed
    await frame.locator('[data-cayu-item="days[1]"]').click();
    await closeWith('Zeile löschen');
    await expect.poll(async () => (await days()).map(day => day.day)).toEqual(['mon', 'sat']);

    // the days are not repeated as a list in the side panel
    await frame.locator('[data-cayu-block="h"]').hover();
    await frame.locator('main').getByRole('button', { name: /Einstellungen/ }).click();
    await expect(browserPage.getByRole('complementary').getByRole('button', { name: /Eintrag hinzufügen/ })).toHaveCount(0);
});

test('eventsAreAddedInOrderAndPastOnesAreMarked', async ({ page: browserPage }) => {
    const day = (offset) => new Date(Date.now() + offset * 86_400_000).toISOString().slice(0, 10);
    const frame = await openEditor(browserPage, { de: { title: 'Termine' } }, [{ type: 'events', id: 'e', data: { events: [
        { title: { de: 'Sommerfest' }, date: day(30) }, { title: { de: 'Elternabend' }, date: day(-3) }] } }]);
    const events = async () => (await loadPage(page.id)).content.blocks[0].data.events;
    const dialog = browserPage.getByRole('dialog', { name: 'Termin' });

    // in order of time; the past one stays in the editor, marked
    await expect(frame.locator('.cayu-events__title')).toHaveText(['Elternabend', 'Sommerfest']);
    await expect(frame.locator('[data-cayu-item="events[1]"]')).toContainText('Vorbei – nicht mehr auf der Website');

    // a new date below the list, typed in the dialog — it takes its place in time
    await frame.getByRole('button', { name: 'Termin hinzufügen' }).click();
    await dialog.getByLabel('Titel').fill('Ferien');
    await dialog.getByLabel('Datum (bei mehreren Tagen: erster Tag)').fill(day(10));
    await dialog.getByLabel('Bis (letzter Tag)').fill(day(12));
    // the times belong to the first and the last day — the hint says where the same hours every day go
    await expect(dialog.getByText('„täglich 8–13 Uhr“ in den Hinweis')).toBeVisible();
    await dialog.getByLabel('Beginn (Uhrzeit am ersten Tag)').fill('18:00');
    await dialog.getByLabel('Ende (Uhrzeit am letzten Tag)').fill('14:00');
    await dialog.getByLabel('Ort').fill('Jugendherberge');
    await dialog.getByRole('button', { name: 'Fertig' }).click();
    await expect.poll(async () => (await events()).map(event => event.title.de)).toEqual(['Sommerfest', 'Elternabend', 'Ferien']);
    await expect(frame.locator('.cayu-events__title')).toHaveText(['Elternabend', 'Ferien', 'Sommerfest']);
    // each time at its own day, not "18:00–14:00" beside the place
    const trip = frame.locator('[data-cayu-item="events[2]"]');
    await expect(trip.locator('.cayu-events__date time')).toHaveText([/, 18:00$/, /, 14:00$/]);
    await expect(trip.locator('.cayu-events__meta')).toHaveText('Jugendherberge');

    // the past one removed
    await frame.locator('[data-cayu-item="events[1]"]').click();
    await dialog.getByRole('button', { name: 'Zeile löschen' }).click();
    await expect.poll(async () => (await events()).map(event => event.title.de)).toEqual(['Sommerfest', 'Ferien']);
});

test('iconIsChangedByClickingItInThePage', async ({ page: browserPage }) => {
    const cards = { type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' }, icon: 'stethoscope' }] } };
    const button = { type: 'button', id: 'button', data: { label: { de: 'Anrufen' }, link: 'tel:1', icon: 'phone' } };
    const frame = await openEditor(browserPage, { de: { title: 'Symbole im Bild' } }, [cards, button]);
    const blocks = async () => (await loadPage(page.id)).content.blocks;

    // the icon of the card itself opens the choice — no side panel needed
    const cardIcon = await frame.locator('.cayu-card__icon').innerHTML();
    await frame.locator('.cayu-card__icon').click();
    const dialog = browserPage.getByRole('dialog', { name: 'Symbol wählen' });
    await dialog.getByLabel('Symbol suchen').fill('herz');
    await dialog.getByRole('button', { name: 'Herzschlag' }).click();
    await expect(dialog).toBeHidden();
    await expect.poll(async () => (await blocks())[0].data.items[0].icon).toBe('heartbeat');
    // the preview is drawn anew after saving — the keys below go to the new one
    await expect.poll(() => frame.locator('.cayu-card__icon').innerHTML()).not.toBe(cardIcon);

    // the same for a button, and with the keyboard
    const icon = frame.getByRole('button', { name: 'Symbol ändern' }).last();
    await icon.focus();
    await icon.press('Enter');
    await dialog.getByLabel('Symbol suchen').fill('kalender');
    await dialog.getByRole('button', { name: 'Kalender', exact: true }).click();
    await expect.poll(async () => (await blocks())[1].data.icon).toBe('calendar');
});

test('cardGetsAnIconChosenInADialog', async ({ page: browserPage, request }) => {
    const cards = { type: 'cards', id: 'cards', data: { items: [{ title: { de: 'Vorsorge' } }] } };
    const frame = await openEditor(browserPage, { de: { title: 'Symbole' } }, [cards]);
    // no icon yet: a "+" in its place in the card
    await frame.locator('[data-cayu-entry="items[0]"]').hover();
    await frame.getByRole('button', { name: 'Symbol hinzufügen' }).click();

    // a grid of named icons; arrow keys move, Enter chooses
    const dialog = browserPage.getByRole('dialog', { name: 'Symbol wählen' });
    // groups with "general" and "health" first; the search filters by name
    await expect(dialog.getByRole('heading', { level: 3 }).first()).toHaveText('Allgemein');
    await expect(dialog.getByRole('heading', { level: 3 }).nth(1)).toHaveText('Gesundheit');
    await expect(dialog.getByLabel('Symbol suchen')).toBeFocused();
    await dialog.getByLabel('Symbol suchen').fill('zahn');
    await expect(dialog.getByRole('status')).toHaveText('2 Symbole gefunden');
    await dialog.getByLabel('Symbol suchen').fill('stethoskop');
    await expect(dialog.getByRole('status')).toHaveText('1 Symbol gefunden');
    await expect(dialog.locator('.cayu-icon-grid').getByRole('button')).toHaveCount(1);
    // also by what an icon is used for: "Kontakt", "Leistungen"
    await dialog.getByLabel('Symbol suchen').fill('kontakt');
    await expect(dialog.getByRole('button', { name: 'Telefon', exact: true })).toBeVisible();
    await expect(dialog.getByRole('button', { name: 'Adressbuch' })).toBeVisible();
    await dialog.getByLabel('Symbol suchen').fill('leistungen');
    await expect(dialog.getByRole('button', { name: 'Checkliste' })).toBeVisible();
    await dialog.getByLabel('Symbol suchen').fill('');
    await expect(dialog.getByRole('button', { name: 'Stethoskop' })).toBeVisible();
    await dialog.getByRole('button', { name: 'Stethoskop' }).focus();
    await browserPage.keyboard.press('ArrowRight');
    await expect(dialog.getByRole('button', { name: 'Herzschlag' })).toBeFocused();
    await browserPage.keyboard.press('Enter');
    await expect(dialog).toBeHidden();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.items[0].icon).toBe('heartbeat');
    await expect(frame.getByRole('button', { name: 'Symbol ändern' })).toBeVisible();

    // and removed again — "no icon" in the same dialog
    await frame.getByRole('button', { name: 'Symbol ändern' }).click();
    await dialog.getByRole('button', { name: 'Kein Symbol' }).click();
    await saved(browserPage);
    expect((await loadPage(page.id)).content.blocks[0].data.items[0].icon ?? null).toBeNull();
});

test('postInLatestPostsOpensThePostInTheEditor', async ({ page: browserPage }) => {
    // an own post, chosen by hand — other tests make and delete posts at the same time
    const slug = uniqueSlug('e2e-oeffnen');
    const title = `E2E Öffnen ${slug}`;
    const own = await createPageWith(slug, { de: { slug, title } }, [], 'POST');
    await publishPage(own.id);
    try {
        const frame = await openEditor(browserPage, { de: { title: 'Neuigkeiten' } }, [{ type: 'latest-posts', id: 'news',
            data: { heading: { de: 'Aktuelles' }, selection: 'chosen', posts: [own.id] } }]);
        // the posts are texts of the posts themselves — their link opens one
        const post = frame.getByRole('link', { name: `Beitrag „${title}“ bearbeiten` });
        await post.click();
        await expect(browserPage).toHaveURL(new RegExp(`/admin/pages/${own.id}$`));
        await expect(browserPage.getByRole('heading', { level: 1 })).toContainText(title);
    } finally {
        await deletePage(own.id);
    }
});

test('postDateIsChosenRightBelowTheTitle', async ({ page: browserPage }) => {
    page = await createPageWith(uniqueSlug('e2e-beitrag'), { de: { title: 'Ein Beitrag' } }, [], 'POST');
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    // a draft has no date yet: the place says when it gets one, and can be clicked
    const date = frame.getByRole('button', { name: 'Datum — wird beim Veröffentlichen gesetzt' });
    await expect(date).toBeVisible();
    // no date field hidden in the page settings any more
    await browserPage.getByRole('button', { name: 'Seite', exact: true }).click();
    await expect(browserPage.getByRole('complementary').getByLabel(/Datum/)).toHaveCount(0);

    // the calendar opens at the date; the chosen day is saved and shown written out
    await date.click();
    await frame.locator('.cayu-edit-date__picker').fill('2025-03-14');
    await expect.poll(async () => (await loadPage(page.id)).postDate).toBe('2025-03-14');
    await expect(frame.getByRole('button', { name: 'Datum ändern (jetzt 14. März 2025)' })).toBeVisible();
});

test('titleIsTypedInTheHeadingOfThePage', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Alter Titel' } }, [{ type: 'text', id: 'txt', data: { text: { de: '<p>Text</p>' } } }]);
    const title = frame.getByRole('textbox', { name: 'Titel der Seite' });
    await title.click();
    await title.press('ControlOrMeta+a');
    await title.pressSequentially('Neuer Titel');
    await expect.poll(async () => (await loadPage(page.id)).translations.de.title).toBe('Neuer Titel');
    // the bar of the editor follows
    await expect(browserPage.getByRole('heading', { level: 1 })).toHaveText('Neuer Titel');
    // emptied: not saved — a page keeps its title
    await title.press('ControlOrMeta+a');
    await title.press('Delete');
    await browserPage.waitForTimeout(1500);
    expect((await loadPage(page.id)).translations.de.title).toBe('Neuer Titel');
});

test('starsOfAQuoteAreSetByClickingThem', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Zitat' } },
        [{ type: 'quote', id: 'q', data: { text: { de: 'Sehr freundlich.' } } }]);
    const rating = async () => (await loadPage(page.id)).content.blocks[0].data.rating ?? null;
    const stars = frame.getByRole('slider', { name: 'Sterne' });
    // without a rating: five empty stars to click (on the website none)
    await expect(stars).toHaveAttribute('aria-valuenow', '0');
    await stars.locator('svg').nth(2).click();
    await expect.poll(rating).toBe(3);
    await expect(stars).toHaveAttribute('aria-valuetext', '3 von 5 Sternen');
    // keyboard
    await stars.press('ArrowRight');
    await expect.poll(rating).toBe(4);
    // the fourth again: no rating
    await stars.locator('svg').nth(3).click();
    await expect.poll(rating).toBeNull();
    // set here, not a second time in the side panel
    await frame.locator('[data-cayu-block="q"]').hover();
    await frame.locator('main').getByRole('button', { name: /Einstellungen/ }).click();
    await expect(browserPage.getByRole('complementary').getByLabel('Sterne')).toHaveCount(0);
});

test('editorNotesImagesWithoutAltTextAndHeadingJumps', async ({ page: browserPage }) => {
    const picture = await uploadMedia(`${uniqueSlug('e2e-ohne-alt')}.png`, png(600, 400));
    try {
        const frame = await openEditor(browserPage, { de: { title: 'Hinweise' } }, [
            { type: 'heading', id: 'h2', data: { text: { de: 'Leistungen' }, level: 2 } },
            { type: 'heading', id: 'h4', data: { text: { de: 'Impfungen' }, level: 4 } },
            { type: 'image', id: 'img', data: { image: picture.id } },
        ]);
        const notice = (id) => frame.locator(`main [data-cayu-block="${id}"] .cayu-edit-notice`);
        await expect(notice('h4')).toContainText('springt von Ebene 2 auf 4');
        await expect(notice('h2')).toHaveCount(0);
        await expect(notice('img')).toContainText('keine Bildbeschreibung (Alt-Text)');

        // own alt text in the side panel → the note goes away
        await frame.locator('[data-cayu-block="img"]').hover();
        await frame.getByRole('button', { name: 'Einstellungen von Bild' }).click();
        const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
        await expect(panel.getByText('keine Bildbeschreibung')).toBeVisible();
        await panel.getByLabel(/Bildbeschreibung/).fill('Wartezimmer mit Stühlen');
        await panel.getByLabel(/Bildbeschreibung/).blur();
        await expect(notice('img')).toHaveCount(0);

        // level 3 closes the gap
        await frame.locator('[data-cayu-block="h4"]').hover();
        await frame.locator('[data-cayu-block="h4"]').getByRole('button', { name: 'Einstellungen von Überschrift' }).click();
        await panel.getByLabel('Ebene').selectOption({ label: 'Ebene 3' });
        await expect(notice('h4')).toHaveCount(0);
    } finally {
        // the page first — a medium in use cannot be deleted
        if (page) {
            await deletePage(page.id);
            page = null;
        }
        await deleteMedia(picture.id);
    }
});

test('formattedTextIsEditedWithTheToolbarAndShortcuts', async ({ page: browserPage, request }) => {
    const target = await createPageWith(uniqueSlug('e2e-ziel'), { de: { title: 'E2E Ziel' } }, []);
    try {
        await publishPage(target.id);
        const frame = await openEditor(browserPage, { de: { title: 'Formatierung' } },
            [{ type: 'text', id: 'txt', data: { text: { de: '<p>Hallo Welt</p>' } } }]);
        const text = frame.locator('main').getByRole('textbox', { name: 'Text' });
        const toolbar = frame.getByRole('toolbar', { name: 'Formatierung' });
        const dialog = browserPage.getByRole('dialog', { name: 'Wohin führt der Link?' });
        const saved = async () => (await loadPage(page.id)).content.blocks[0].data.text.de;

        // a word, made bold with the shortcut — the toolbar shows it as pressed
        await text.click();
        await text.press('End');
        await text.pressSequentially(' wichtig');
        for (let index = 0; index < 'wichtig'.length; index++) {
            await text.press('Shift+ArrowLeft');
        }
        await text.press('Control+b');
        await expect(toolbar.getByRole('button', { name: /^Fett/ })).toHaveAttribute('aria-pressed', 'true');
        await expect.poll(saved).toMatch(/<(b|strong)>wichtig<\/(b|strong)>/);

        // the word becomes a link to a page of the website, chosen like the link of a button
        await text.press('Control+k');
        await dialog.getByText('Seite dieser Website').click();
        await dialog.getByLabel('Seite', { exact: true }).selectOption({ label: `E2E Ziel (/${target.translations.de.slug}/)` });
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect.poll(saved).toContain(`href="page:${target.id}"`);
        // cursor into the link (on its first letter — at its very edge it counts as outside): the dialog shows the page
        await text.press('ArrowLeft');
        await text.press('ArrowRight');
        await toolbar.getByRole('button', { name: /^Link setzen/ }).click();
        await expect(dialog.getByRole('radio', { name: 'Seite dieser Website' })).toBeChecked();
        await dialog.getByText('Andere Website').click();
        await dialog.getByLabel('Adresse der Website').fill('www.example.org');
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect.poll(saved).toContain('href="https://www.example.org"');

        // removed again
        await text.click();
        await text.press('End');
        await text.press('ArrowLeft');
        await toolbar.getByRole('button', { name: 'Link entfernen' }).click();
        await expect.poll(saved).not.toContain('href=');

        // nothing selected: the page's title becomes the text of the link — nobody reads "page:…"
        await text.click();
        await text.press('End');
        await text.pressSequentially(' Mehr unter ');
        await text.press('Control+k');
        await dialog.getByText('Seite dieser Website').click();
        await dialog.getByLabel('Seite', { exact: true }).selectOption({ label: `E2E Ziel (/${target.translations.de.slug}/)` });
        await dialog.getByRole('button', { name: 'Übernehmen' }).click();
        await expect.poll(saved).toContain(`<a href="page:${target.id}" rel="noopener">E2E Ziel</a>`);
        await expect(text).not.toContainText('page:');

        await toolbar.getByRole('button', { name: 'Nummerierte Liste' }).click();
        await expect.poll(saved).toContain('<ol>');

        // on the website the link is the page's address (published from outside: the editor's work is done)
        await publishPage(page.id);
        const html = await (await request.get(`/${page.translations.de.slug}/`)).text();
        expect(html).toContain(`<a href="/${target.translations.de.slug}/" rel="noopener">E2E Ziel</a>`);
        expect(html).not.toContain('page:');

    } finally {
        await deletePage(target.id);
    }
});

test('pastedCvKeepsItsStructureAndSubheadingsAreSetWithTheToolbar', async ({ page: browserPage, request }) => {
    const medium = await uploadMedia('e2e-portraet.png', png(900, 900, [120, 140, 160]), { de: 'Porträt' });
    try {
        const frame = await openEditor(browserPage, { de: { title: 'Lebenslauf' } }, [{ type: 'text-image', id: 'ti', data: {
            heading: { de: 'Dr. Ben Beispiel' }, text: { de: '<p>Alt</p>' }, image: medium.id } }]);
        const text = frame.locator('main').getByRole('textbox', { name: 'Text' });
        const toolbar = frame.getByRole('toolbar', { name: 'Formatierung' });
        const saved = async () => (await loadPage(page.id)).content.blocks[0].data.text.de;

        // pasted from a website: heading and list stay, indenting, fonts and the image go
        await text.click();
        await text.press('ControlOrMeta+a');
        await text.evaluate((element, html) => {
            const data = new DataTransfer();
            data.setData('text/html', html);
            data.setData('text/plain', 'Lebenslauf');
            // set on the event itself: Firefox leaves the clipboard of a made-up paste event empty
            const paste = new ClipboardEvent('paste', { bubbles: true, cancelable: true });
            Object.defineProperty(paste, 'clipboardData', { value: data });
            element.dispatchEvent(paste);
        }, '<h2 style="font-family:Georgia">Lebenslauf</h2><ul><li>&nbsp; &nbsp; 2014: Approbation</li>'
            + '<li><b>2015</b>: Promotion</li></ul><img src="x.png"><p>Fachgebiet</p>');
        await expect.poll(saved).toBe('<h3>Lebenslauf</h3><ul><li>2014: Approbation</li><li><strong>2015</strong>: Promotion</li></ul>'
            + '<p>Fachgebiet</p>');

        // the last paragraph becomes a subheading with the toolbar — and back
        await text.press('ControlOrMeta+End');
        const button = toolbar.getByRole('button', { name: 'Zwischenüberschrift' });
        await button.click();
        await expect(button).toHaveAttribute('aria-pressed', 'true');
        await expect.poll(saved).toContain('<h3>Fachgebiet</h3>');
        await button.click();
        await expect.poll(saved).toContain('<p>Fachgebiet</p>');
        await button.click();
        await expect.poll(saved).toContain('<h3>Fachgebiet</h3>');

        // on the website one level below the block's heading
        await browserPage.getByRole('button', { name: 'Veröffentlichen' }).click();
        await expect(browserPage.getByText(/^Veröffentlicht: DE/)).toBeVisible();
        const slug = (await loadPage(page.id)).translations.de.slug;
        const html = await (await request.get(`/${slug}/`)).text();
        expect(html).toContain('<h3>Lebenslauf</h3>');
        expect(html).toContain('<h3>Fachgebiet</h3>');
    } finally {
        // the page uses the image — remove it first, or the image stays in the library
        await deletePage(page.id);
        page = null;
        await deleteMedia(medium.id);
    }
});

test('subheadingButtonOnlyInLongTexts', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Kurz' } }, [{ type: 'cards', id: 'cards', data: {
        items: [{ title: { de: 'Karte' }, text: { de: '<p>Kurz</p>' } }] } }]);
    await frame.locator('main').getByRole('textbox', { name: 'Text' }).click();
    const toolbar = frame.getByRole('toolbar', { name: 'Formatierung' });
    await expect(toolbar.getByRole('button', { name: /^Fett/ })).toBeVisible();
    await expect(toolbar.getByRole('button', { name: 'Zwischenüberschrift' })).toBeHidden();
});

test('rejectedSaveShowsWhatWentWrong', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Abgelehnt' } },
        [{ type: 'text', id: 'txt', data: { text: { de: '<p>Hallo</p>' } } }]);
    // the server refuses the page, e.g. a component still carries a setting that was removed
    await browserPage.route(`**/api/admin/pages/${page.id}`, (route) => (route.request().method() === 'PUT'
        ? route.fulfill({ status: 400, contentType: 'application/json',
            body: JSON.stringify({ code: 'block.unknownField', details: { blockId: 'txt', field: 'imageSize' } }) })
        : route.continue()));
    const text = frame.locator('main').getByRole('textbox', { name: 'Text' });
    await text.click();
    await text.press('End');
    await text.pressSequentially(' Welt');
    await expect(browserPage.getByRole('alert')).toContainText('Ein Baustein enthält eine Einstellung, die es nicht mehr gibt.');
    await expect(browserPage.getByRole('alert')).not.toContainText('Das hat nicht geklappt');
});

test('leavingRightAfterTypingKeepsTheLastWordsAlsoWithASlowServer', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Schnell weg' } }, [HERO]);
    await browserPage.route(`**/api/admin/pages/${page.id}`, async (route) => {
        await new Promise(resolve => { setTimeout(resolve, SLOW_ANSWER); });
        await route.continue();
    });
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' und tschüss');
    await browserPage.locator('.cayu-editor a[href="/admin/pages"]').first().click();
    await expect(browserPage).toHaveURL(/\/admin\/pages$/);
    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt und tschüss');
});

test('leavingAsksWhenTheLastChangesCannotBeSaved', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage, { de: { title: 'Ohne Netz' } }, [HERO]);
    await browserPage.route(`**/api/admin/pages/${page.id}`, (route) => (route.request().method() === 'PUT' ? route.abort() : route.continue()));
    const heading = frame.getByRole('textbox', { name: 'Überschrift' });
    await heading.click();
    await heading.press('End');
    await heading.pressSequentially(' ohne Netz');
    const back = browserPage.locator('.cayu-editor a[href="/admin/pages"]').first();
    const question = browserPage.getByRole('alertdialog', { name: 'Änderungen verwerfen?' });

    await back.click();
    await question.getByRole('button', { name: 'Abbrechen' }).click();
    await expect(browserPage).toHaveURL(new RegExp(`/admin/pages/${page.id}$`));
    await expect(heading).toHaveText('Hallo Welt ohne Netz');

    // the network is back: leaving saves and asks nothing
    await browserPage.unroute(`**/api/admin/pages/${page.id}`);
    await back.click();
    await expect(browserPage).toHaveURL(/\/admin\/pages$/);
    expect((await loadPage(page.id)).content.blocks[0].data.heading.de).toBe('Hallo Welt ohne Netz');
});
