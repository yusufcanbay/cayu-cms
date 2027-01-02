/*
 * Main menu and website settings, every palette with every component. Every test puts the demo state
 * back. One file on purpose: the site-wide project runs the tests of a file one after another — two files would
 * change the design at the same time.
 */
import { test, expect } from '@playwright/test';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { createAllComponentsPage, removeAllComponentsPage } from '../support/components.js';
import { chooseSignLanguage, createPage, loadCustomCss, saveCustomCss, createPageWith, loadAiSettings, saveAiSettings, deleteForm, deleteMedia, deletePage, deleteStatement, findMediaByName, findPageBySlug, loadDesign, loadMenu, loadPage, loadSignLanguage, loadSite, loadStatement, loadStoredFooter, publishPage, resetMailServer, restoreFooter, saveDesign, saveMenu, savePage, saveSite, saveStatement, uniqueSlug, uploadMedia } from '../support/api.js';
import { phoneMp4 } from '../support/videos.js';
import { png } from '../support/images.js';
import { palettes } from '../../services/design-system/js/sitePalette.js';
import { violations } from '../support/axe.js';
import { HOME_TITLE, SITE, TITLES } from '../support/test-site.js';
import { alfaFailures } from '../support/alfa.js';
import { ibmViolations } from '../support/ibm.js';


const WORDPRESS_EXPORT = path.join(path.dirname(fileURLToPath(import.meta.url)), '../support/wordpress-export.xml');
test.describe.configure({ mode: 'serial' });

// The run starts from a known design and known languages and puts the ones in use back afterwards (support/design-state.js).

const THEMES = ['klar', 'sanft', 'solide', 'elegant', 'frisch', 'klassisch', 'minimal', 'freundlich', 'amtlich'];
const SCHEMES = ['calm', 'vivid', 'brand'];
const PALETTES = ['violet', 'indigo', 'blue', 'cyan', 'teal', 'green', 'olive', 'yellow', 'amber', 'orange', 'deeporange', 'red', 'pink', 'purple', 'terracotta', 'brown', 'slate'];

// Ticket #24: the contact bar above the header, switched on in the design — phone and mail of the main address, a link to the opening hours
test('contactBarShowsWhatTheWebsiteAlreadyHas', async ({ page }) => {
    const before = await loadDesign();
    try {
        await page.goto('/admin/design');
        await expect(page.getByRole('checkbox', { name: 'Kontaktleiste über dem Kopf' })).not.toBeChecked();
        await saveDesign({ ...before, contactBar: true });
        await page.goto(SITE.contact);
        const bar = page.getByRole('banner').locator('.cayu-contact-bar');
        await expect(bar.getByRole('link').first()).toBeVisible();
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveDesign(before);
    }
    await page.goto(SITE.contact);
    await expect(page.locator('.cayu-contact-bar')).toHaveCount(0);
});

test('entryWithoutTargetIsRefused', async ({ page }) => {
    await page.goto('/admin/menu');
    const main = page.getByRole('region', { name: 'Hauptmenü' });
    await main.getByRole('button', { name: 'Eintrag hinzufügen' }).click();
    await main.getByRole('listitem').last().getByLabel('Beschriftung DE', { exact: true }).fill('Ohne Ziel');
    await main.getByRole('button', { name: 'Hauptmenü speichern' }).click();
    await expect(page.getByRole('alert')).toHaveText('Jeder Eintrag braucht eine Seite oder einen Link.');
});

test('leavingTheMenuWithChangesNotSavedAsksFirst', async ({ page }) => {
    await page.goto('/admin/menu');
    const label = page.getByRole('region', { name: 'Hauptmenü' }).getByRole('listitem').first().getByLabel('Beschriftung DE', { exact: true });
    const question = page.getByRole('alertdialog', { name: 'Änderungen verwerfen?' });
    const media = page.getByRole('link', { name: 'Medien', exact: true });
    await label.fill('Noch nicht gespeichert');

    await media.click();
    await question.getByRole('button', { name: 'Abbrechen' }).click();
    await expect(page).toHaveURL(/\/admin\/menu$/);
    await expect(label).toHaveValue('Noch nicht gespeichert');

    await media.click();
    await question.getByRole('button', { name: 'Verlassen' }).click();
    await expect(page).toHaveURL(/\/admin\/media$/);
    expect((await loadMenu('MAIN'))[0].labels.de).not.toBe('Noch nicht gespeichert');
});

test('websiteNameAndLanguagesAreChanged', async ({ page, request }) => {
    const before = await loadSite();
    try {
        await page.goto('/admin/settings');
        await page.getByLabel('Name der Website').fill('Praxis am Markt');
        await page.getByRole('checkbox', { name: 'Français' }).check();
        await page.getByRole('checkbox', { name: 'Leichte Sprache (Deutsch)' }).uncheck();
        await page.locator('form.cayu-settings__form').getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText('Die Einstellungen sind gespeichert.')).toBeVisible();

        const site = await loadSite();
        expect(site.name).toBe('Praxis am Markt');
        expect(site.languages).toEqual(['de', 'en', 'fr']);
        expect(site.easyLanguages).toEqual([]);
        const html = await (await request.get('/')).text();
        expect(html).toContain(`<title>${HOME_TITLE} – Praxis am Markt</title>`);
        expect(html).not.toContain('Leichte Sprache</a>');
    } finally {
        await saveSite(before);
    }
});

test('websiteIsKeptOutOfSearchEnginesAndLetInAgain', async ({ page, request }) => {
    const before = await loadSite();
    const box = page.getByRole('checkbox', { name: 'Suchmaschinen dürfen die Website finden' });
    const save = async () => {
        await page.locator('form.cayu-settings__form').getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText('Die Einstellungen sind gespeichert.')).toBeVisible();
    };
    try {
        // on as it comes: robots.txt lets them in, the pages say nothing against it
        await page.goto('/admin/settings');
        await expect(box).toBeChecked();
        expect(await (await request.get('/robots.txt')).text()).toContain('Allow: /');

        // off while the website is being built: robots.txt and every page keep them out — also a page published later
        await box.uncheck();
        await save();
        expect((await loadSite()).searchEngines).toBe(false);
        expect(await (await request.get('/robots.txt')).text()).toBe('User-agent: *\nDisallow: /\n');
        for (const path of [SITE.home, SITE.contact, SITE.post]) {
            expect(await (await request.get(path)).text(), path).toContain('<meta name="robots" content="noindex">');
        }
        await page.reload();
        await expect(box).not.toBeChecked();
        expect(await violations(page)).toEqual([]);

        // on again: as before
        await box.check();
        await save();
        expect(await (await request.get('/robots.txt')).text()).toContain('Sitemap:');
        expect(await (await request.get(SITE.home)).text()).not.toContain('noindex');
    } finally {
        await saveSite(before);
    }
});

test('headerKeepsNameAndAidsInTheFirstRowAndTheMenuBelow', async ({ page }) => {
    const before = await loadSite();
    const boxes = async () => ({
        name: await page.locator('.cayu-header__brand').boundingBox(),
        tools: await page.locator('.cayu-header__tools').boundingBox(),
        menu: await page.getByRole('navigation', { name: 'Hauptmenü' }).boundingBox(),
    });
    try {
        await page.setViewportSize({ width: 1280, height: 800 });
        for (const name of ['Hausarztpraxis Dr. Muster', 'Städtische Gemeinschaftsschule mit gymnasialer Oberstufe am Lindenpark Musterstadt']) {
            await saveSite({ ...before, name });
            await page.goto(SITE.home);
            const { name: brand, tools, menu } = await boxes();
            // search and easy language at the top right, beside the name — the menu in a row of its own below both
            expect(tools.y, name).toBeLessThan(brand.y + brand.height);
            // right edge of the row: where the menu below ends too (the container's padding aside)
            expect(Math.abs(tools.x + tools.width - (menu.x + menu.width)), name).toBeLessThanOrEqual(2);
            expect(brand.x + brand.width, name).toBeLessThanOrEqual(tools.x);
            expect(menu.y, name).toBeGreaterThanOrEqual(Math.max(brand.y + brand.height, tools.y + tools.height));
            expect(await page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth), name).toBe(true);
        }
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveSite(before);
    }
});

test('designIsChosenAndAppliedToTheWebsite', async ({ page, request }) => {
    const before = await loadDesign();
    try {
        await page.goto('/admin/design');
        await expect(page.locator('.cayu-design__frame')).toBeVisible();
        // the radios are visually hidden — people click the labels
        await colourGroup(page, 'Farbe').locator('label', { hasText: 'Petrol' }).click();
        await page.locator('label', { hasText: 'Seitlich links' }).click();
        await colourGroup(page, 'Ecken').locator('label', { hasText: 'Eckig' }).click();
        await page.locator('label', { hasText: 'Systemschrift' }).click();
        await expect(colourGroup(page, 'Farbe').getByRole('radio', { name: 'Petrol' })).toBeChecked();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();

        const css = await (await request.get('/assets/design.css')).text();
        expect(css).toContain('palette "teal"');
        await page.goto('/');
        await expect(page.locator('body')).toHaveClass(/cayu-nav-side/);
        // corners and font are classes of <html> — what the browser really uses, also in the type scale made on :root
        await expect(page.locator('html')).toHaveClass(/cayu-corners-square/);
        await expect(page.locator('html')).toHaveClass(/cayu-font-system/);
        const used = await page.evaluate(() => ({
            corner: getComputedStyle(document.documentElement).getPropertyValue('--md-sys-shape-corner-full').trim(),
            text: getComputedStyle(document.querySelector('main p, main li, main') ?? document.body).fontFamily,
        }));
        expect(used.corner).toBe('0');
        expect(used.text).toContain('system-ui');
        expect(used.text).not.toContain('Roboto');
        // side navigation: the menu is a column next to the content on large screens
        const header = await page.locator('.cayu-header').boundingBox();
        const main = await page.locator('main').boundingBox();
        expect(header.x + header.width).toBeLessThanOrEqual(main.x + 1);
    } finally {
        await saveDesign(before);
    }
});

test('everyNavigationVariantIsAccessibleOnDesktopAndPhone', async ({ page }) => {
    const before = await loadDesign();
    const found = {};
    try {
        for (const nav of ['top', 'centered', 'side', 'hamburger', 'panel']) {
            await saveDesign({ ...before, nav });
            for (const [device, viewport] of [['desktop', { width: 1280, height: 900 }], ['phone', { width: 390, height: 844 }]]) {
                await page.setViewportSize(viewport);
                await page.goto(SITE.contact);
                found[`${nav}-${device}`] = await violations(page);
                // the menu can always be reached: as a list or behind the menu button
                const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
                if (!(await menu.getByRole('link', { name: 'Kontakt' }).first().isVisible())) {
                    await menu.getByText('Menü', { exact: true }).filter({ visible: true }).click();
                }
                await expect(menu.getByRole('link', { name: 'Kontakt' }).first()).toBeVisible();
            }
        }
    } finally {
        await saveDesign(before);
    }
    expect(Object.values(found).flat()).toEqual([]);
});

test('menuButtonStandsOnTheRightAndOpensOverThePage', async ({ page }) => {
    const before = await loadDesign();
    try {
        await saveDesign({ ...before, nav: 'hamburger' });
        for (const width of [1280, 390]) {
            await page.setViewportSize({ width, height: 800 });
            await page.goto('/');
            const header = page.locator('.cayu-header');
            const button = page.getByRole('navigation', { name: 'Hauptmenü' }).getByText('Menü', { exact: true }).filter({ visible: true });
            const height = (await header.boundingBox()).height;
            const box = await button.boundingBox();
            // at the right end of the header's content (its container has some padding)
            const inner = await page.locator('.cayu-header__inner').boundingBox();
            expect(inner.x + inner.width - (box.x + box.width)).toBeLessThanOrEqual(16);
            await button.click();
            await expect(page.getByRole('navigation', { name: 'Hauptmenü' }).getByRole('link', { name: 'Kontakt' }).last()).toBeVisible();
            // the open menu lies over the page — the header keeps its height
            expect((await header.boundingBox()).height).toBe(height);
            expect(await violations(page)).toEqual([]);
        }
    } finally {
        await saveDesign(before);
    }
});

test('menuEntryGetsAnIconInTheMenuSettings', async ({ page, request }) => {
    const before = await loadMenu('MAIN');
    try {
        // from a menu without icons (whatever was chosen meanwhile comes back afterwards)
        await saveMenu('MAIN', before.map(entry => ({ ...entry, icon: null })));
        await page.goto('/admin/menu');
        const main = page.getByRole('region', { name: 'Hauptmenü' });
        await main.getByRole('button', { name: 'Auswählen', exact: true }).first().click();
        await page.getByRole('dialog', { name: 'Symbol wählen' }).getByRole('button', { name: 'Haus', exact: true }).click();
        await expect(main.getByRole('img', { name: 'Haus', exact: true })).toBeVisible();
        await main.getByRole('button', { name: 'Hauptmenü speichern' }).click();
        await expect(page.getByText('Hauptmenü ist gespeichert.')).toBeVisible();
        expect((await loadMenu('MAIN'))[0].icon).toBe('home');
        // on the website the icon stands before the label, hidden from screen readers
        const home = await (await request.get('/')).text();
        expect(home).toMatch(/<span class="cayu-nav__icon"><svg [^>]*aria-hidden="true"/);
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveMenu('MAIN', before);
    }
});

test('newPageCanGoIntoTheMainMenu', async ({ page, request }) => {
    const title = `E2E Menü ${uniqueSlug('m')}`;
    const before = await loadMenu('MAIN');
    try {
        await page.goto('/admin/pages');
        await page.getByRole('button', { name: 'Neue Seite' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        await dialog.getByLabel('Titel').fill(title);
        const slug = await dialog.getByLabel('Adresse').inputValue();
        await dialog.getByRole('button', { name: 'Anlegen' }).click();
        await expect(page.getByText(`„${title}“ ist angelegt.`)).toBeVisible();
        await page.getByRole('row', { name: new RegExp(title) }).getByRole('button', { name: `„${title}“ veröffentlichen` }).click();
        await expect(page.getByRole('row', { name: new RegExp(title) }).getByText('Veröffentlicht', { exact: true })).toBeVisible();

        const home = await (await request.get('/')).text();
        expect(home).toContain(`href="/${slug}/">${title}</a>`);
        await deletePage((await findPageBySlug(slug)).id);
    } finally {
        await saveMenu('MAIN', before.filter((item) => !item.labels.de?.startsWith('E2E')));
    }
});

test('newPageIsAddedFromTheEndOfTheMenuInTheEditor', async ({ page }) => {
    const title = `E2E Menü ${uniqueSlug('m')}`;
    const before = await loadMenu('MAIN');
    const start = await createPageWith(uniqueSlug('e2e-menue-start'), { de: { title: 'Start der Prüfung' } }, []);
    let created = null;
    try {
        await page.setViewportSize({ width: 1600, height: 1000 });
        await page.goto(`/admin/pages/${start.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        await frame.locator('.cayu-nav__list').getByRole('button', { name: 'Neue Seite im Hauptmenü' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        await expect(dialog.getByLabel('Im Hauptmenü')).toHaveValue('main');
        await dialog.getByLabel('Titel').fill(title);
        const slug = await dialog.getByLabel('Adresse').inputValue();
        await dialog.getByRole('button', { name: 'Anlegen' }).click();

        // the new page opens to be filled in, and is the last entry of the main menu
        await expect.poll(async () => (await findPageBySlug(slug))?.id ?? null).not.toBeNull();
        created = await findPageBySlug(slug);
        await expect(page).toHaveURL(new RegExp(`/admin/pages/${created.id}$`));
        const menu = await loadMenu('MAIN');
        expect(menu.at(-1)).toMatchObject({ pageId: created.id, labels: { de: title } });
    } finally {
        if (created) {
            await deletePage(created.id);
        }
        await deletePage(start.id);
        await saveMenu('MAIN', before.filter((item) => !item.labels.de?.startsWith('E2E')));
    }
});

test('mainEntriesAreDraggedAndMovedWithArrowsInTheEditor', async ({ page }) => {
    const before = await loadMenu('MAIN');
    const created = [];
    try {
        for (const name of ['Eins', 'Zwei', 'Drei']) {
            created.push(await createPageWith(uniqueSlug(`e2e-reihe-${name.toLowerCase()}`), { de: { title: `E2E ${name}` } }, []));
        }
        // added in front of the menu as it is (replacing it would drop labels of languages switched off)
        const ours = created.map((createdPage, index) => ({ labels: { de: `E2E ${['Eins', 'Zwei', 'Drei'][index]}` }, pageId: createdPage.id, url: null, level: 0, icon: null }));
        await saveMenu('MAIN', [...ours, ...before]);
        const order = async () => (await loadMenu('MAIN')).map(item => item.labels.de).filter(label => label?.startsWith('E2E'));

        await page.setViewportSize({ width: 1600, height: 1000 });
        await page.goto(`/admin/pages/${created[0].id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        const entry = (name) => frame.locator('.cayu-nav__list > [data-cayu-menu-entry]', { hasText: name });

        // dragged like a tile: "Drei" in front of "Eins"
        const from = await entry('E2E Drei').boundingBox();
        const to = await entry('E2E Eins').boundingBox();
        await page.mouse.move(from.x + from.width / 2, from.y + from.height / 2);
        await page.mouse.down();
        await page.mouse.move(to.x + 4, to.y + to.height / 2, { steps: 12 });
        await page.mouse.up();
        await expect.poll(order).toEqual(['E2E Drei', 'E2E Eins', 'E2E Zwei']);
        // the drag opened no page
        await expect(page).toHaveURL(new RegExp(`/admin/pages/${created[0].id}$`));

        // keyboard: the arrow moves it one place, the focus stays on it
        await entry('E2E Drei').getByRole('button', { name: '„E2E Drei“ nach rechts' }).focus();
        await page.keyboard.press('Enter');
        await expect.poll(order).toEqual(['E2E Eins', 'E2E Drei', 'E2E Zwei']);
        await expect(frame.getByRole('button', { name: '„E2E Drei“ nach rechts' })).toBeFocused();

        // a click still opens the page
        await entry('E2E Zwei').locator('a').click();
        await expect(page).toHaveURL(new RegExp(`/admin/pages/${created[1].id}$`));
    } finally {
        for (const createdPage of created) {
            await deletePage(createdPage.id);
        }
        await saveMenu('MAIN', before);
    }
});

test('languageSwitchedOffDisappearsFromTheEditorAndKeepsItsTexts', async ({ page }) => {
    const site = await loadSite();
    let created = null;
    try {
        // English on to give the page its English texts, then off
        await saveSite({ ...site, languages: ['de', 'en'] });
        created = await createPageWith(uniqueSlug('e2e-sprache-aus'), {
            de: { title: 'Sprache aus' }, en: { title: 'Language off', slug: uniqueSlug('e2e-language-off') } }, []);
        await saveSite({ ...site, languages: ['de'], easyLanguages: [] });
        await page.goto(`/admin/pages/${created.id}`);
        const views = page.getByRole('group', { name: 'Sprache der Seite' });
        await expect(views.getByRole('button', { name: 'DE' })).toBeVisible();
        await expect(views.getByRole('button', { name: 'EN' })).toHaveCount(0);

        // switched on again: English is back, with its text
        await saveSite({ ...site, languages: ['de', 'en'] });
        await page.reload();
        await views.getByRole('button', { name: 'EN' }).click();
        await page.getByRole('button', { name: 'Seite', exact: true }).click();
        await expect(page.getByLabel('Titel', { exact: true })).toHaveValue('Language off');
    } finally {
        await saveSite(site);
        if (created) {
            await deletePage(created.id);
        }
    }
});

/*
 * What happens in real life: a website starts with two languages, later one is switched off — everything must go on
 * working (website, editor, menu, media, list of pages), and its texts must come back when it is switched on again.
 */
test('secondLanguageIsSwitchedOffAndOnAgainWithoutLosingAnything', async ({ page, request }) => {
    const site = await loadSite();
    const menuBefore = await loadMenu('MAIN');
    const slug = uniqueSlug('e2e-sprachen');
    const enSlug = uniqueSlug('e2e-languages');
    const name = uniqueSlug('e2e-sprachen-bild');
    // unique, so leftovers of a run that broke off cannot be mistaken for this one
    const label = `E2E ${slug}`;
    let created = null;
    let medium = null;
    try {
        await test.step('two languages: page, image and menu entry in German and English, both online', async () => {
            await saveSite({ ...site, languages: ['de', 'en'] });
            medium = await uploadMedia(`${name}.png`, png(400, 300), { de: 'Praxis von außen', en: 'Practice from outside' });
            created = await createPageWith(slug, { de: { title: 'Sprachen' }, en: { title: 'Languages', slug: enSlug } },
                [{ type: 'hero', id: 'hero', data: { heading: { de: 'Hallo', en: 'Hello' } } }]);
            await saveMenu('MAIN', [{ labels: { de: label, en: 'E2E Languages' }, pageId: created.id, url: null, level: 0, icon: null },
                ...menuBefore]);
            await publishPage(created.id);
            expect((await request.get(`/${slug}/`)).status()).toBe(200);
            expect((await request.get(`/en/${enSlug}/`)).status()).toBe(200);
        });

        await test.step('English off: the website has no English any more', async () => {
            await saveSite({ ...site, languages: ['de'], easyLanguages: (site.easyLanguages ?? []).filter(language => language === 'de') });
            expect((await request.get(`/en/${enSlug}/`)).status()).toBe(404);
            const html = await (await request.get(`/${slug}/`)).text();
            expect(html).not.toContain('hreflang="en"');
            expect(html).not.toContain('href="/en/');
        });

        await test.step('editor: only German shown, typing is saved, publishing names only German, English texts stay', async () => {
            await page.setViewportSize({ width: 1600, height: 1000 });
            await page.goto(`/admin/pages/${created.id}`);
            const views = page.getByRole('group', { name: 'Sprache der Seite' });
            await expect(views.getByRole('button', { name: 'DE' })).toBeVisible();
            await expect(views.getByRole('button', { name: 'EN' })).toHaveCount(0);
            const heading = page.frameLocator('.cayu-editor__frame').getByRole('textbox', { name: 'Überschrift' });
            await heading.click();
            await heading.press('End');
            await heading.pressSequentially(' Musterstadt');
            await expect(page.getByRole('status').filter({ hasText: /^Gespeichert$/ })).toBeVisible();
            await page.getByRole('button', { name: 'Veröffentlichen' }).click();
            await expect(page.getByText(/^Veröffentlicht: DE\./)).toBeVisible();
            const saved = await loadPage(created.id);
            expect(saved.content.blocks[0].data.heading).toEqual({ de: 'Hallo Musterstadt', en: 'Hello' });
            expect(saved.translations.en.title).toBe('Languages');
        });

        await test.step('menu: moved in the editor, the English label stays', async () => {
            const frame = page.frameLocator('.cayu-editor__frame');
            // the arrows show on hover or focus — here with the keyboard
            await frame.getByRole('button', { name: `„${label}“ nach rechts` }).focus();
            await page.keyboard.press('Enter');
            await expect.poll(async () => (await loadMenu('MAIN')).findIndex(item => item.pageId === created.id)).toBe(1);
            const entry = (await loadMenu('MAIN')).find(item => item.pageId === created.id);
            expect(entry.labels).toEqual({ de: label, en: 'E2E Languages' });
        });

        await test.step('media: only the German alt text is shown, saving keeps the English one', async () => {
            await page.goto('/admin/media');
            await page.getByRole('button', { name: new RegExp(`${name}\\.jpg`) }).click();
            const dialog = page.getByRole('dialog', { name: 'Medium bearbeiten' });
            await expect(dialog.getByLabel('Bildbeschreibung (Alt-Text) EN', { exact: true })).toHaveCount(0);
            await dialog.getByLabel('Bildbeschreibung (Alt-Text) DE', { exact: true }).fill('Eingang der Praxis');
            await dialog.getByRole('button', { name: 'Speichern' }).click();
            await expect(page.getByText(`„${name}.jpg“ ist gespeichert.`)).toBeVisible();
            expect((await findMediaByName(`${name}.jpg`)).altTexts).toEqual({ de: 'Eingang der Praxis', en: 'Practice from outside' });
        });

        await test.step('list of pages: only German', async () => {
            await page.goto('/admin/pages');
            const row = page.getByRole('row', { name: new RegExp(slug) });
            // each language as "DE: veröffentlicht"
            await expect(row).toContainText('DE');
            await expect(row).not.toContainText('EN');
        });

        await test.step('English on again: its texts are back and go online', async () => {
            await saveSite({ ...site, languages: ['de', 'en'] });
            await page.goto(`/admin/pages/${created.id}`);
            await page.getByRole('group', { name: 'Sprache der Seite' }).getByRole('button', { name: 'EN' }).click();
            await expect(page.frameLocator('.cayu-editor__frame').getByRole('textbox', { name: 'Überschrift' })).toHaveText('Hello');
            await publishPage(created.id);
            const english = await request.get(`/en/${enSlug}/`);
            expect(english.status()).toBe(200);
            expect(await english.text()).toContain('Hello');
        });
    } finally {
        if (created) {
            await deletePage(created.id);
        }
        await saveMenu('MAIN', menuBefore);
        await saveSite(site);
        if (medium) {
            await deleteMedia(medium.id);
        }
    }
});

test('panelOpensFromTheRightWithSubPagesToOpen', async ({ page }) => {
    const before = await loadDesign();
    try {
        for (const theme of THEMES) {
            await saveDesign({ ...before, theme, nav: 'panel' });
            for (const width of [1280, 390]) {
                await page.setViewportSize({ width, height: 800 });
                await page.goto('/');
                const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
                await menu.getByRole('button', { name: 'Menü', exact: true }).click();
                const panel = page.locator('#cayu-nav-popover');
                await expect(panel).toBeVisible();
                // over the whole height at the right edge
                // (once it has slid in)
                await expect.poll(() => panel.boundingBox().then(box => Math.round(box.x + box.width)), theme).toBe(width);
                expect(Math.round((await panel.boundingBox()).height)).toBe(800);
                // the sub pages are closed until their arrow opens them; the name stays a link
                const services = panel.getByRole('link', { name: 'Leistungen', exact: true });
                await expect(services).toBeVisible();
                const open = panel.locator('summary', { hasText: 'Unterseiten von Leistungen' });
                const sub = open.locator('xpath=following-sibling::ul');
                await expect(sub).toBeHidden();
                await open.click();
                await expect(sub).toBeVisible();
                expect(await violations(page), `${theme} ${width}`).toEqual([]);
                await page.getByRole('button', { name: 'Menü schließen' }).click();
                await expect(panel).toBeHidden();
                await menu.getByRole('button', { name: 'Menü', exact: true }).click();
                await page.keyboard.press('Escape');
                await expect(panel).toBeHidden();
            }
            // on a sub page: the way to it is open from the start, its entries marked — readable in every theme
            await page.setViewportSize({ width: 1280, height: 800 });
            await page.goto('/');
            await page.getByRole('navigation', { name: 'Hauptmenü' }).getByRole('button', { name: 'Menü', exact: true }).click();
            const panel = page.locator('#cayu-nav-popover');
            await panel.locator('summary', { hasText: 'Unterseiten von Leistungen' }).click();
            const sub = panel.locator('summary', { hasText: 'Unterseiten von Leistungen' }).locator('xpath=following-sibling::ul').getByRole('link').first();
            const href = await sub.getAttribute('href');
            await page.goto(href);
            await page.getByRole('navigation', { name: 'Hauptmenü' }).getByRole('button', { name: 'Menü', exact: true }).click();
            // a modal dialog: the page behind it cannot be reached
            await expect.poll(() => panel.evaluate(element => element.matches(':modal'))).toBe(true);
            await expect(panel.locator(`a[href="${href}"]`)).toHaveAttribute('aria-current', 'page');
            await expect(panel.locator(`a[href="${href}"]`)).toBeVisible();
            expect(await violations(page), `${theme} sub page`).toEqual([]);
        }
    } finally {
        await saveDesign(before);
    }
});

test('mainEntryWithSubPagesShowsAndSaysIt', async ({ page }) => {
    const before = await loadDesign();
    try {
        for (const theme of THEMES) {
            await saveDesign({ ...before, theme, nav: 'top' });
            await page.goto('/');
            const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
            // screen readers hear it, the eye sees a small arrow after the label (as on the tabs) — only where there are sub pages
            await expect(menu.getByRole('link', { name: 'Leistungen (mit Unterseiten)', exact: true }).first()).toBeVisible();
            const arrow = (name) => menu.getByRole('link', { name, exact: false }).first().locator('.cayu-more');
            await expect(arrow('Leistungen'), theme).toBeVisible();
            await expect(arrow('Team'), theme).toHaveCount(0);
        }
    } finally {
        await saveDesign(before);
    }
});

test('subPagesAreTabsOfTheirSection', async ({ page }) => {
    // the test website has "Impfungen" and "Hausbesuche" below "Leistungen" — its menu only, entries added meanwhile come back
    const before = await loadDesign();
    const menuBefore = await loadMenu('MAIN');
    const found = {};
    try {
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        await saveMenu('MAIN', menuBefore.filter(entry => demo.includes(entry.labels.de)));
        for (const theme of THEMES) {
            await saveDesign({ ...before, theme, nav: 'top' });
            await page.goto(SITE.vaccinations);
            // the header shows only main entries; the section's main entry is marked
            const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
            await expect(menu.getByRole('link', { name: 'Leistungen' }).first()).toHaveClass(/cayu-nav__link--section/);
            await expect(menu.getByRole('link', { name: 'Hausbesuche' }).first()).toBeHidden();
            // the section's pages as tabs below the header, the current one marked
            const tabs = page.getByRole('navigation', { name: 'Untermenü Leistungen' });
            await expect(tabs.getByRole('link')).toHaveText(['Übersicht', 'Impfungen', 'Hausbesuche']);
            await expect(tabs.getByRole('link', { name: 'Impfungen' })).toHaveAttribute('aria-current', 'page');
            found[theme] = await violations(page);
            await tabs.getByRole('link', { name: 'Übersicht' }).click();
            await expect(page).toHaveURL(new RegExp(`${SITE.services}$`));
            await expect(page.getByRole('navigation', { name: 'Untermenü Leistungen' })
                .getByRole('link', { name: 'Übersicht' })).toHaveAttribute('aria-current', 'page');
        }
        // pages without sub pages have no tabs
        await page.goto(SITE.team);
        await expect(page.locator('.cayu-subnav')).toHaveCount(0);
        // the side navigation too: only main entries in its column, the sub pages as tabs above the content
        await saveDesign({ ...before, nav: 'side' });
        await page.setViewportSize({ width: 1280, height: 800 });
        await page.goto(SITE.vaccinations);
        const column = page.getByRole('navigation', { name: 'Hauptmenü' });
        await expect(column.getByRole('link', { name: 'Hausbesuche' })).toHaveCount(0);
        await expect(column.getByRole('link', { name: 'Leistungen (mit Unterseiten)' }).first()).toBeVisible();
        const sideTabs = page.getByRole('navigation', { name: 'Untermenü Leistungen' });
        await expect(sideTabs.getByRole('link')).toHaveText(['Übersicht', 'Impfungen', 'Hausbesuche']);
        // the tabs stand next to the column, above the content
        const columnBox = await page.locator('.cayu-header').boundingBox();
        const tabsBox = await page.locator('.cayu-subnav').boundingBox();
        expect(tabsBox.x).toBeGreaterThanOrEqual(columnBox.x + columnBox.width - 1);
        found.side = await violations(page);
    } finally {
        await saveDesign(before);
        await saveMenu('MAIN', menuBefore);
    }
    expect(found).toEqual({ ...Object.fromEntries(THEMES.map(theme => [theme, []])), side: [] });
});

test('subEntriesAreArrangedInTheMenuSettings', async ({ page }) => {
    const before = await loadMenu('MAIN');
    try {
        // from the demo's menu (whatever else was added meanwhile)
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        await saveMenu('MAIN', before.filter(entry => demo.includes(entry.labels.de)));
        await page.goto('/admin/menu');
        const main = page.getByRole('region', { name: 'Hauptmenü' });
        await expect(main.getByText('Unterpunkt von „Leistungen“')).toHaveCount(2);
        // "Hausbesuche" (entry 4) out of the group, then "Team" (now entry 5) below "Hausbesuche"
        await main.getByRole('button', { name: 'Eintrag 4 ausrücken (wieder Hauptpunkt)' }).click();
        await main.getByRole('button', { name: 'Eintrag 5 einrücken (Unterpunkt von „Hausbesuche“)' }).click();
        await main.getByRole('button', { name: 'Hauptmenü speichern' }).click();
        await expect(page.getByText('Hauptmenü ist gespeichert.')).toBeVisible();
        expect((await loadMenu('MAIN')).map(entry => `${'-'.repeat(entry.level)}${entry.labels.de}`))
            .toEqual(['Start', 'Leistungen', '-Impfungen', 'Hausbesuche', '-Team', 'Kontakt']);
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveMenu('MAIN', before);
    }
});

test('aThirdLevelIsMadeInTheMenuSettingsAndItsPagesBecomeTheTabsWithTheWayAbove', async ({ page, request }) => {
    const before = await loadMenu('MAIN');
    try {
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        await saveMenu('MAIN', before.filter(entry => demo.includes(entry.labels.de)));
        await page.goto('/admin/menu');
        const main = page.getByRole('region', { name: 'Hauptmenü' });
        // "Hausbesuche" (entry 4) below "Impfungen": the third level
        await main.getByRole('button', { name: 'Eintrag 4 einrücken (Unterpunkt von „Impfungen“)' }).click();
        await expect(main.getByText('Unterpunkt von „Impfungen“')).toBeVisible();
        await main.getByRole('button', { name: 'Hauptmenü speichern' }).click();
        await expect(page.getByText('Hauptmenü ist gespeichert.')).toBeVisible();
        const saved = await loadMenu('MAIN');
        expect(saved.map(entry => `${'-'.repeat(entry.level)}${entry.labels.de}`))
            .toEqual(['Start', 'Leistungen', '-Impfungen', '--Hausbesuche', 'Team', 'Kontakt']);
        expect(await violations(page)).toEqual([]);

        // on the website: one row of tabs, now the pages of "Impfungen" — back up through the way above
        const visits = await loadPage(saved[3].pageId);
        await page.goto(`/${visits.translations.de.slug}/`);
        await expect(page.getByRole('navigation', { name: 'Untermenü Leistungen' })).toHaveCount(0);
        const tabs = page.getByRole('navigation', { name: 'Untermenü Impfungen' });
        await expect(tabs.getByRole('link')).toHaveText(['Übersicht', 'Hausbesuche']);
        await expect(tabs.getByRole('link', { name: 'Hausbesuche' })).toHaveAttribute('aria-current', 'page');
        const way = page.getByRole('navigation', { name: 'Sie sind hier' });
        await expect(way.getByRole('link')).toHaveText(['Startseite', 'Leistungen', 'Impfungen', 'Hausbesuche']);
        expect(await violations(page)).toEqual([]);
        await way.getByRole('link', { name: 'Leistungen' }).click();
        // the tab of "Impfungen" says it has pages below — for screen readers in words
        await expect(page.getByRole('navigation', { name: 'Untermenü Leistungen' })
            .getByRole('link', { name: 'Impfungen (mit Unterseiten)', exact: true })).toBeVisible();
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveMenu('MAIN', before);
    }
});

test('aMenuEntryOfADraftSaysItIsNotOnTheWebsiteYet', async ({ page, request }) => {
    const before = await loadMenu('MAIN');
    const draft = await createPage(uniqueSlug('e2e-entwurf'), 'E2E Entwurf');
    try {
        await saveMenu('MAIN', [...before, { labels: { de: 'E2E Entwurf' }, pageId: draft.id, url: null, level: 0, icon: null }]);
        await page.goto('/admin/menu');
        const entry = page.getByRole('region', { name: 'Hauptmenü' }).getByRole('listitem').last();
        await expect(entry.getByText('Entwurf', { exact: true })).toBeVisible();
        await expect(entry.getByText('Die Seite ist noch ein Entwurf. Auf der Website erscheint der Eintrag erst, wenn Sie die Seite veröffentlichen.')).toBeVisible();
        expect(await violations(page)).toEqual([]);
        // on the website: not there
        const home = await (await request.get('/')).text();
        expect(home).not.toContain('E2E Entwurf');
    } finally {
        await saveMenu('MAIN', before);
        await deletePage(draft.id);
    }
});

test('pagesNotOnlineAreCountedAndListedAndAPageIsTakenOffTheWebsiteAndBack', async ({ page, request }) => {
    const before = await loadMenu('MAIN');
    const slug = uniqueSlug('e2e-offline');
    const created = await createPage(slug, 'E2E Vorübergehend');
    try {
        await publishPage(created.id);
        await saveMenu('MAIN', [...before, { labels: { de: 'E2E Vorübergehend' }, pageId: created.id, url: null, level: 0, icon: null }]);

        // in the editor: taken off the website for a while — it stays as a draft
        await page.goto(`/admin/pages/${created.id}`);
        await page.getByRole('button', { name: 'Von der Website nehmen' }).click();
        await expect(page.getByText('„E2E Vorübergehend“ ist nicht mehr auf der Website und bleibt als Entwurf.', { exact: false })).toBeVisible();
        expect((await loadPage(created.id)).status).toBe('DRAFT');
        expect((await request.get(`/${slug}/`)).status()).toBe(404);
        // its menu entry in the preview: dashed, and said in words
        const entry = page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Hauptmenü' })
            .getByRole('link', { name: /E2E Vorübergehend.*Entwurf, noch nicht auf der Website/ }).first();
        await expect(entry).toHaveClass(/cayu-edit-draft/);
        expect(await violations(page)).toEqual([]);

        // the red number at "Seiten" (in the navigation beside the editor's full screen) leads to the pages not online
        await page.goto('/admin/media');
        const count = page.getByRole('navigation', { name: 'Hauptnavigation' }).getByRole('link', { name: /Seiten noch nicht oder nicht ganz online/ });
        await expect(count).toBeVisible();
        await count.click();
        await expect(page).toHaveURL(/\/admin\/pages\?filter=not-online$/);
        await expect(page.getByRole('button', { name: /^Nicht oder nicht ganz online/ })).toHaveAttribute('aria-pressed', 'true');
        await expect(page.getByRole('cell', { name: /E2E Vorübergehend/ }).first()).toBeVisible();
        const all = await (await request.get('/api/admin/pages')).json();
        const online = all.filter(candidate => candidate.status === 'PUBLISHED' && !candidate.unpublishedChanges);
        await expect(page.locator('tbody tr')).toHaveCount(all.length - online.length);
        expect(await violations(page)).toEqual([]);

        // and back: published again, the page is on the website once more (publishing itself has its own tests)
        await publishPage(created.id);
        expect((await request.get(`/${slug}/`)).status()).toBe(200);
    } finally {
        await saveMenu('MAIN', before);
        await deletePage(created.id);
    }
});

test('tabsOfASectionAreMovedLikeTheMainEntries', async ({ page }) => {
    const before = await loadMenu('MAIN');
    const design = await loadDesign();
    try {
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        await saveMenu('MAIN', before.filter(entry => demo.includes(entry.labels.de)));
        await saveDesign({ ...design, nav: 'top' });
        await page.goto('/admin/pages');
        await page.getByRole('link', { name: TITLES.services, exact: true }).click();
        const tabs = page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Untermenü Leistungen' });
        await expect(tabs.getByRole('link', { name: /Hausbesuche/ })).toBeVisible();
        // "Hausbesuche" one to the left with the arrow that shows on the tab (dragging moves the same)
        await tabs.getByRole('link', { name: /Hausbesuche/ }).hover();
        await tabs.getByRole('button', { name: '„Hausbesuche“ nach links' }).click();
        await expect.poll(async () => (await loadMenu('MAIN')).map(entry => `${'-'.repeat(entry.level)}${entry.labels.de}`))
            .toEqual(['Start', 'Leistungen', '-Hausbesuche', '-Impfungen', 'Team', 'Kontakt']);
        // a tab moves only among its siblings: the first has no way left
        await expect(page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Untermenü Leistungen' })
            .getByRole('button', { name: '„Hausbesuche“ nach links' })).toBeDisabled();
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveDesign(design);
        await saveMenu('MAIN', before);
    }
});

test('aSubPageIsTakenOffTheWebsiteFromTheMenuPanel', async ({ page }) => {
    const before = await loadMenu('MAIN');
    const design = await loadDesign();
    const sub = await createPage(uniqueSlug('e2e-unter'), 'E2E Unterseite online');
    try {
        await publishPage(sub.id);
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        const menu = before.filter(entry => demo.includes(entry.labels.de));
        const services = menu.findIndex(entry => entry.labels.de === 'Leistungen');
        menu.splice(services + 1, 0, { labels: { de: 'E2E Unterseite online' }, pageId: sub.id, url: null, level: 1, icon: null });
        await saveMenu('MAIN', menu);
        await saveDesign({ ...design, nav: 'top' });

        await page.goto('/admin/pages');
        await page.getByRole('link', { name: TITLES.services, exact: true }).click();
        await page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Hauptmenü' })
            .getByRole('link', { name: 'Menüpunkt „Leistungen“ bearbeiten' }).first().click();
        const panel = page.getByRole('complementary');
        // the open page itself, and each sub page that is online
        await expect(panel.getByRole('button', { name: 'Von der Website nehmen', exact: true })).toBeVisible();
        await panel.getByRole('button', { name: '„E2E Unterseite online“ von der Website nehmen' }).click();
        await expect(page.getByText('„E2E Unterseite online“ ist nicht mehr auf der Website und bleibt als Entwurf.', { exact: false })).toBeVisible();
        expect((await loadPage(sub.id)).status).toBe('DRAFT');
        // now a draft: marked in the list, no button any more — and the page itself stays online
        await expect(panel.getByRole('listitem').filter({ hasText: 'E2E Unterseite online' }).getByText('Entwurf', { exact: true })).toBeVisible();
        await expect(panel.getByRole('button', { name: '„E2E Unterseite online“ von der Website nehmen' })).toHaveCount(0);
        expect((await loadPage(menu[services].pageId)).status).toBe('PUBLISHED');
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveDesign(design);
        await saveMenu('MAIN', before);
        await deletePage(sub.id);
    }
});

test('activeMenuEntryIsEditedBesideThePageAndOtherEntriesOpenTheirPage', async ({ page }) => {
    const before = await loadMenu('MAIN');
    const design = await loadDesign();
    const title = `E2E Unterseite ${uniqueSlug('u')}`;
    try {
        // the demo's menu only — entries added meanwhile (also below "Leistungen") come back afterwards
        const demo = ['Start', 'Leistungen', 'Impfungen', 'Hausbesuche', 'Team', 'Kontakt'];
        await saveMenu('MAIN', before.filter(entry => demo.includes(entry.labels.de)));
        // the menu as a row (the installation may use the menu button)
        await saveDesign({ ...design, nav: 'top' });
        await page.goto('/admin/pages');
        await page.getByRole('link', { name: TITLES.services, exact: true }).click();
        const frame = page.frameLocator('.cayu-editor__frame');
        const menu = frame.getByRole('navigation', { name: 'Hauptmenü' });

        // the entry of this page: its settings beside the page
        await menu.getByRole('link', { name: 'Menüpunkt „Leistungen“ bearbeiten' }).first().click();
        const panel = page.getByRole('complementary');
        await expect(panel.getByRole('heading', { name: 'Menüpunkt „Leistungen“' })).toBeVisible();
        // the menu stands in a row: its place is changed to the left and right
        await expect(panel.getByRole('button', { name: '← Nach links' })).toBeVisible();
        await expect(panel.getByRole('button', { name: '→ Nach rechts' })).toBeVisible();
        await expect(panel.getByRole('listitem')).toHaveText([/Impfungen/, /Hausbesuche/]);
        await panel.getByRole('button', { name: '„Hausbesuche“ nach oben' }).click();
        await expect(panel.getByRole('listitem')).toHaveText([/Hausbesuche/, /Impfungen/]);
        await panel.getByLabel('Beschriftung DE', { exact: true }).fill('Unsere Leistungen');
        await panel.getByLabel('Beschriftung DE', { exact: true }).press('Tab');
        await expect(menu.getByRole('link', { name: /Unsere Leistungen/ }).first()).toBeVisible();
        expect(await violations(page)).toEqual([]);

        // a new sub page: created and hung below, this page stays open
        await panel.getByRole('button', { name: '+ Neue Unterseite von „Unsere Leistungen“' }).click();
        const dialog = page.getByRole('dialog', { name: 'Neue Seite' });
        const services = (await loadMenu('MAIN')).findIndex(entry => entry.labels.de === 'Unsere Leistungen');
        await expect(dialog.getByLabel('Im Hauptmenü')).toHaveValue(String(services));
        await dialog.getByLabel('Titel').fill(title);
        await dialog.getByRole('button', { name: 'Anlegen' }).click();
        await expect(panel.getByRole('listitem')).toHaveText([/Hausbesuche/, /Impfungen/, new RegExp(title)]);
        const saved = await loadMenu('MAIN');
        expect(saved.map(entry => `${'-'.repeat(entry.level)}${entry.labels.de}`).slice(services, services + 4))
            .toEqual(['Unsere Leistungen', '-Hausbesuche', '-Impfungen', `-${title}`]);
        await deletePage(saved[services + 3].pageId);

        // other entries open their page in the editor — also sub pages (tabs of the section)
        await page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Untermenü Unsere Leistungen' })
            .getByRole('link', { name: 'Seite „Impfungen“ öffnen' }).click();
        await expect(page.getByRole('heading', { level: 1 })).toContainText('Impfungen');
        await page.frameLocator('.cayu-editor__frame').getByRole('navigation', { name: 'Hauptmenü' })
            .getByRole('link', { name: 'Seite „Team“ öffnen' }).first().click();
        await expect(page.getByRole('heading', { level: 1 })).toContainText('Team');
    } finally {
        await saveMenu('MAIN', before);
        await saveDesign(design);
    }
});

test('labelOfThePagesMenuEntryIsTypedRightInTheMenu', async ({ page }) => {
    const before = await loadMenu('MAIN');
    const design = await loadDesign();
    try {
        await saveDesign({ ...design, nav: 'top' });
        await page.goto('/admin/pages');
        await page.getByRole('link', { name: TITLES.team, exact: true }).click();
        const frame = page.frameLocator('.cayu-editor__frame');
        const menu = frame.getByRole('navigation', { name: 'Hauptmenü' });

        // the label of this page's entry is typed where it shows; the settings open beside it, the cursor stays
        const label = menu.getByRole('textbox', { name: 'Beschriftung im Menü' }).first();
        await label.click();
        const panel = page.getByRole('complementary');
        await expect(panel.getByRole('heading', { name: 'Menüpunkt „Team“' })).toBeVisible();
        await expect(label).toBeFocused();
        await label.press('ControlOrMeta+a');
        await label.pressSequentially('Unser Team');
        await expect.poll(async () => (await loadMenu('MAIN')).some(entry => entry.labels.de === 'Unser Team')).toBe(true);
        await expect(panel.getByLabel('Beschriftung DE', { exact: true })).toHaveValue('Unser Team');

        // only this page's entry: the others open their page
        await expect(menu.getByRole('link', { name: 'Seite „Start“ öffnen' }).first().getByRole('textbox')).toHaveCount(0);
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveMenu('MAIN', before);
        await saveDesign(design);
    }
});

test('mailServerIsTestedBeforeSavingAndResetInTheSettings', async ({ page }) => {
    // the local Docker runs in test mode: nothing goes out. Ends with the mail server of the installation again.
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'E-Mail-Versand' });
        await expect(section.getByText(/^Testbetrieb: Mails werden nur ins Protokoll/)).toBeVisible();
        await section.getByLabel('Mailserver (SMTP)').fill('smtp.example.org');
        // SSL/TLS: the usual port comes along
        await section.getByLabel('Verschlüsselung').selectOption('tls');
        await expect(section.getByLabel('Port', { exact: true })).toHaveValue('465');
        await section.getByLabel('Benutzername').fill('praxis@example.org');
        await section.getByLabel('Passwort', { exact: true }).fill('Geheim-123!');
        await section.getByLabel('Absender-Adresse').fill('website@example.org');

        // a test mail with what is typed — before saving
        await section.getByLabel('Test-Mail an').fill('praxis@example.org');
        await section.getByRole('button', { name: 'Test-Mail senden' }).click();
        await expect(section.getByText('Testbetrieb: Die Test-Mail an praxis@example.org steht nur im Protokoll des Servers.')).toBeVisible();

        // exact: below, "Adresse für Warnungen speichern" has the word too
        await section.getByRole('button', { name: 'Speichern', exact: true }).click();
        await expect(section.getByText('Der Mailserver ist gespeichert — Formulare nutzen ihn ab sofort.')).toBeVisible();
        // the password is never shown again
        await expect(section.getByLabel('Passwort', { exact: true })).toHaveValue('');
        await expect(section.getByText('Gespeichert (verschlüsselt). Leer lassen, um es zu behalten.')).toBeVisible();
        expect(await violations(page)).toEqual([]);

        await section.getByRole('button', { name: 'Einstellung der Installation verwenden' }).click();
        await expect(section.getByText('Es gilt wieder der Mailserver der Installation.')).toBeVisible();
    } finally {
        await resetMailServer();
    }
});

test('everyThemeWithEveryPaletteIsAccessibleWithEveryComponent', async ({ page }) => {
    test.setTimeout(600_000);
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        for (const theme of THEMES) {
            const primaries = new Set();
            // every colour mood: calm (M3 Tonal Spot), vivid (M3 Vibrant), brand (M3 Fidelity)
            for (const scheme of SCHEMES) {
                for (const color of PALETTES) {
                    // the footer of the test website has columns: contact and opening hours, in every theme and palette
                    await saveDesign({ ...before, theme, color, scheme, stickyHeader: true });
                    await page.goto(setup.path);
                    await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
                    primaries.add(await page.evaluate(() => ['primary', 'secondary-container', 'tertiary-container']
                        .map(role => getComputedStyle(document.body).getPropertyValue(`--md-sys-color-${role}`).trim()).join(' ')));
                    found[`${theme}/${scheme}/${color}`] = await violations(page);
                }
            }
            // guard: the browser really showed each palette (not a cached stylesheet)
            expect(primaries.size, theme).toBe(PALETTES.length * SCHEMES.length);

            // on the phone, with the menu open (the header looks different in every theme)
            await page.setViewportSize({ width: 390, height: 844 });
            await page.goto(setup.path);
            await page.getByRole('navigation', { name: 'Hauptmenü' }).getByText('Menü', { exact: true }).filter({ visible: true }).click();
            found[`${theme}/phone`] = await violations(page);
            await page.setViewportSize({ width: 1280, height: 720 });
        }
        const expected = {};
        THEMES.forEach(theme => {
            SCHEMES.forEach(scheme => PALETTES.forEach(color => { expected[`${theme}/${scheme}/${color}`] = []; }));
            expected[`${theme}/phone`] = [];
        });
        expect(found).toEqual(expected);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

/** Elements wider than the window (WCAG 1.4.10): selector and right edge, the first five. */
async function overflowing(page) {
    return page.evaluate(() => {
        const width = document.documentElement.clientWidth;
        if (document.documentElement.scrollWidth <= width) {
            return [];
        }
        return [...document.body.querySelectorAll('*')]
            .filter(element => element.getBoundingClientRect().right > width + 1 && getComputedStyle(element).position !== 'fixed')
            .filter(element => ![...element.children].some(child => child.getBoundingClientRect().right > width + 1))
            .slice(0, 5)
            .map(element => `${element.tagName.toLowerCase()}.${[...element.classList].join('.')} → ${Math.round(element.getBoundingClientRect().right)}px`);
    });
}

/**
 * Tabs through the page (forwards, then backwards — then the browser puts the element at the top edge) and notes every
 * element that is completely behind the header that stays at the top (WCAG 2.4.11).
 */
async function focusHiddenByHeader(page, steps) {
    const hidden = [];
    for (const key of ['Tab', 'Shift+Tab']) {
        for (let step = 0; step < steps; step++) {
            await page.keyboard.press(key);
            const found = await page.evaluate(() => {
                const focused = document.activeElement;
                const header = document.querySelector('.cayu-header');
                if (!focused || focused === document.body || !header || header.contains(focused)
                        || getComputedStyle(header).position !== 'sticky') {
                    return null;
                }
                // completely hidden: at none of its points is it what one sees there — the header is on top
                const box = focused.getBoundingClientRect();
                const points = [[0.5, 0.5], [0.1, 0.1], [0.9, 0.1], [0.1, 0.9], [0.9, 0.9]]
                    .map(([across, down]) => [box.left + box.width * across, box.top + box.height * down])
                    .filter(([left, top]) => top >= 0 && top < window.innerHeight);
                const seen = points.some(([left, top]) => {
                    const shown = document.elementFromPoint(left, top);
                    return shown !== null && (focused.contains(shown) || shown.contains(focused));
                });
                const behind = box.width > 0 && points.length > 0 && !seen && points.some(([left, top]) => header.contains(document.elementFromPoint(left, top)));
                return behind ? `${focused.tagName.toLowerCase()} „${(focused.textContent || focused.getAttribute('aria-label') || '').trim().slice(0, 30)}“` : null;
            });
            if (found && !hidden.includes(found)) {
                hidden.push(found);
            }
        }
    }
    return hidden;
}

test('everyThemeReflowsAt320PixelsAndTheHeaderNeverHidesTheFocus', async ({ page }) => {
    test.setTimeout(300_000);
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        for (const theme of THEMES) {
            await saveDesign({ ...before, theme, stickyHeader: true });

            // 320 CSS pixels = 1280 px zoomed to 400 %: nothing may stick out sideways, also with the menu open
            await page.setViewportSize({ width: 320, height: 640 });
            await page.goto(setup.path);
            await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
            found[`${theme}/320`] = await overflowing(page);
            await page.getByRole('navigation', { name: 'Hauptmenü' }).getByText('Menü', { exact: true }).filter({ visible: true }).click();
            found[`${theme}/320/menu`] = await overflowing(page);

            // a big screen: the header stays at the top while the keyboard goes through the whole page
            await page.setViewportSize({ width: 1280, height: 720 });
            await page.goto(setup.path);
            const focusable = await page.locator('a[href], button, input, select, textarea, summary, [tabindex="0"]').filter({ visible: true }).count();
            found[`${theme}/focus`] = await focusHiddenByHeader(page, focusable + 2);
        }
        // counter-check: without the room kept free above (scroll-padding) the header does hide the focus — so the
        // check above really looks
        await saveDesign({ ...before, theme: 'klar', stickyHeader: true });
        await page.goto(setup.path);
        // (the website's CSP allows no style sheet from outside — the CSSOM it does)
        await page.evaluate(() => document.documentElement.style.setProperty('scroll-padding-top', '0px', 'important'));
        const focusable = await page.locator('a[href], button, input, select, textarea, summary, [tabindex="0"]').filter({ visible: true }).count();
        expect(await focusHiddenByHeader(page, focusable + 2)).not.toEqual([]);
        const expected = {};
        THEMES.forEach(theme => {
            expected[`${theme}/320`] = [];
            expected[`${theme}/320/menu`] = [];
            expected[`${theme}/focus`] = [];
        });
        expect(found).toEqual(expected);
    } finally {
        await page.setViewportSize({ width: 1280, height: 720 });
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

test('accessibilityStatementIsMadeFromTheOverviewAndLinkedFromEveryPage', async ({ page, request }) => {
    const footer = await loadStoredFooter();
    const before = (await loadStatement()).statement;
    let made = null;
    try {
        await page.goto('/admin/accessibility');
        const section = page.getByRole('region', { name: 'Erklärung zur Barrierefreiheit' });
        // the law and the complaints body are written on the page itself — the form says so
        await expect(section.getByText(/ergänzen auf der Seite selbst/)).toBeVisible();
        await section.getByLabel('Name der Stelle').fill('E2E Grundschule am Park');
        await section.getByLabel('Ansprechperson', { exact: true }).fill('Sekretariat');
        await section.getByLabel('Telefon').fill('030 1234567');
        await section.getByLabel('E-Mail-Adresse').fill('e2e-barriere@example.org');
        await section.getByRole('button', { name: 'Barriere hinzufügen' }).click();
        const barrier = section.getByRole('group', { name: 'Barriere 1' });
        await barrier.getByLabel('Was ist nicht barrierefrei?').fill('Alte Elternbriefe als PDF');
        await barrier.getByLabel('Beschreibung').fill('Die Briefe vor 2024 sind eingescannt.');
        await barrier.getByLabel('Was tun Sie dagegen?').fill('Wir stellen sie als Text auf die Seite.');
        await barrier.getByLabel('Bis wann?').fill('Ende 2026');
        await barrier.getByLabel('Barrierefreie Alternative').fill('Auf Anfrage per E-Mail.');
        // with a known barrier the website is not fully accessible
        await expect(section.getByRole('radio', { name: 'Vollständig' })).toBeDisabled();
        expect(await violations(page)).toEqual([]);

        await section.getByRole('button', { name: 'Erklärung erstellen' }).click();
        await expect(section.getByRole('status').filter({ hasText: 'als Entwurf gespeichert' })).toBeVisible();
        made = (await loadStatement()).statement;
        await section.getByRole('link', { name: 'Erklärung öffnen' }).click();
        await expect(page).toHaveURL(new RegExp(`/admin/pages/${made.pageId}$`));

        // barriers the check found on the other pages of the website come in with gaps ("[[Bis wann?]]") that people fill
        // in on the page — the test fills them, so the statement does not depend on what else is on the website
        const draft = await loadPage(made.pageId);
        const filled = JSON.parse(JSON.stringify(draft.content.blocks).replace(/\[\[[^\]]*\]\]/g, 'E2E: wird geprüft'));
        await savePage(made.pageId, { translations: draft.translations, content: { blocks: filled }, version: draft.version });
        // checked and published: on the website, and in the footer of every page
        await publishPage(made.pageId);
        // "barrierefreiheit" — or the next free address, if the website has a page of that name already
        const address = `/${(await loadPage(made.pageId)).translations.de.slug}/`;
        expect(address).toMatch(/^\/barrierefreiheit(-\d+)?\/$/);
        const statement = await (await request.get(address)).text();
        expect(statement).toContain('E2E Grundschule am Park');
        expect(statement).toContain('Alte Elternbriefe als PDF');
        expect(statement).toContain('WCAG');
        const home = await (await request.get('/')).text();
        expect(home.slice(home.indexOf('<footer'))).toContain(`href="${address}"`);
    } finally {
        if (made?.pageId) {
            const pageData = await loadPage(made.pageId);
            const form = pageData.content.blocks.find(block => block.type === 'form');
            await deletePage(made.pageId);
            if (form) {
                await deleteForm(form.data.form);
            }
        }
        await restoreFooter(footer);
        if (before) {
            await saveStatement(before);
        } else {
            await deleteStatement();
        }
    }
});

test('pageInSignLanguageIsMadeFromTheOverviewAndLinkedInTheHeaderOnceOnline', async ({ page, request }) => {
    // the test makes its own page: the website's own one is put aside meanwhile — untouched — and chosen again after
    const own = (await loadSignLanguage()).pageId;
    let made = null;
    let video = null;
    try {
        if (own) {
            await chooseSignLanguage(null);
        }
        await page.goto('/admin/accessibility');
        const section = page.getByRole('region', { name: 'Deutsche Gebärdensprache' });
        await section.getByRole('button', { name: 'Seite für Gebärdensprache anlegen' }).click();
        await expect(section.getByRole('status')).toContainText('Die Seite ist angelegt.');
        expect(await violations(page)).toEqual([]);
        await section.getByRole('link', { name: 'Seite öffnen' }).click();
        made = page.url().split('/admin/pages/')[1];
        // the template: a video still to be added — no link anywhere yet
        await expect(page.frameLocator('.cayu-editor__frame').locator('[data-cayu-block="dgs"]')).toBeVisible();
        expect(await (await request.get('/')).text()).not.toContain('cayu-sign-link');

        // with its video it goes online: every page links it in the header
        video = await uploadMedia(`${uniqueSlug('e2e-dgs')}.mp4`, phoneMp4(), {}, 'video/mp4');
        const current = await loadPage(made);
        const blocks = current.content.blocks.filter(block => block.id !== 'hint')
            .map(block => block.type === 'video' ? { ...block, data: { ...block.data, video: video.id } } : block);
        await savePage(made, { translations: current.translations, content: { blocks }, version: current.version });
        await publishPage(made);
        await page.goto('/');
        const link = page.getByRole('link', { name: 'Gebärdensprache' });
        // gebaerdensprache, or the next free address if the website's own page has it
        await expect(link).toHaveAttribute('href', `/${current.translations.de.slug}/`);
        expect(await violations(page)).toEqual([]);
        await link.click();
        await expect(page.getByRole('heading', { level: 1, name: 'Gebärdensprache' })).toBeVisible();
        await expect(page.getByRole('link', { name: 'Gebärdensprache' })).toHaveAttribute('aria-current', 'page');
    } finally {
        if (made) {
            await deletePage(made);
        }
        if (video) {
            await deleteMedia(video.id);
        }
        if (own) {
            await chooseSignLanguage(own);
        }
    }
});

test('everyThemePassesAlfaAndIbmToo', async ({ browser }) => {
    test.setTimeout(300_000);
    // the engines are injected into the page — only here the website's CSP is bypassed; nothing may leave the machine
    const context = await browser.newContext({ bypassCSP: true });
    const outside = [];
    await context.route('**/*', (route) => {
        const host = new URL(route.request().url()).hostname;
        if (host === 'localhost' || host === '127.0.0.1') {
            return route.continue();
        }
        outside.push(route.request().url());
        return route.abort();
    });
    const page = await context.newPage();
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        for (const theme of THEMES) {
            await saveDesign({ ...before, theme, stickyHeader: true });
            await page.goto(setup.path);
            await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
            found[theme] = { alfa: await alfaFailures(page), ibm: await ibmViolations(page) };
        }
        expect(found).toEqual(Object.fromEntries(THEMES.map(theme => [theme, { alfa: [], ibm: [] }])));
        expect(outside, 'nothing leaves the machine').toEqual([]);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
        await context.close();
    }
});

test('visitorsWhoAskForMoreContrastGetSevenToOne', async ({ page, request }) => {
    test.setTimeout(180_000);
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        // the system setting "increase contrast" of the visitor
        await page.emulateMedia({ contrast: 'more' });
        const found = {};
        for (const theme of THEMES) {
            for (const [color, scheme] of [['blue', 'calm'], ['yellow', 'vivid']]) {
                await saveDesign({ ...before, theme, color, scheme });
                await page.goto(setup.path);
                await expect(page.getByRole('heading', { level: 1, name: 'Willkommen in der Praxis' })).toBeVisible();
                // the high contrast palette is in use, not the standard one
                const css = await (await request.get('/assets/design.css')).text();
                const high = css.slice(css.indexOf('@media (prefers-contrast: more)')).match(/--md-sys-color-primary: (#[0-9a-f]{6});/)[1];
                const shown = await page.evaluate(() => getComputedStyle(document.body).getPropertyValue('--md-sys-color-primary').trim());
                expect(shown, `${theme}/${color}`).toBe(high);
                // WCAG AAA text contrast (7:1) — axe rule color-contrast-enhanced
                found[`${theme}/${scheme}/${color}`] = await violations(page, { rules: ['color-contrast-enhanced'] });
            }
        }
        expect(Object.values(found).flat()).toEqual([]);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

test('everyFontIsChosenInTheDesignAndReallyLoadsOnTheWebsite', async ({ page }) => {
    const before = await loadDesign();
    // option → [font of the text, font of the headings]
    const fonts = {
        atkinson: ['Atkinson Hyperlegible Next', 'Atkinson Hyperlegible Next'], inter: ['Inter', 'Inter'], nunito: ['Nunito', 'Nunito'],
        barlow: ['Barlow', 'Barlow'], lexend: ['Lexend', 'Lexend'], opensans: ['Open Sans', 'Open Sans'], fira: ['Fira Sans', 'Fira Sans'],
        merriweather: ['Merriweather', 'Merriweather'], source: ['Source Sans 3', 'Source Serif 4'], elegant: ['Source Sans 3', 'Playfair Display'],
    };
    try {
        // chosen in the design page like an admin does
        await saveDesign({ ...before, font: 'roboto' });
        await page.goto('/admin/design');
        await page.locator('label', { hasText: 'Playfair + Source Sans' }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect((await loadDesign()).font).toBe('elegant');

        for (const [option, [text, heading]] of Object.entries(fonts)) {
            await saveDesign({ ...before, font: option });
            await page.goto(SITE.contact);
            const used = await page.evaluate(async () => {
                await document.fonts.ready;
                return {
                    body: getComputedStyle(document.body).fontFamily,
                    heading: getComputedStyle(document.querySelector('h1')).fontFamily,
                    loaded: [...document.fonts].filter(face => face.status === 'loaded').map(face => face.family.replace(/"/g, '')),
                };
            });
            expect(used.body, option).toContain(text);
            expect(used.heading, option).toContain(heading);
            // the files are really there: the browser has loaded both faces
            expect(used.loaded, option).toEqual(expect.arrayContaining([text, heading]));
        }
    } finally {
        await saveDesign(before);
    }
});

test('accentColourAndBackgroundAreChosenInTheDesignAndReachTheWebsite', async ({ page }) => {
    const before = await loadDesign();
    try {
        await saveDesign({ ...before, color: 'blue', scheme: 'brand', background: 'tinted', accentColor: null });
        await page.goto('/admin/design');
        await colourGroup(page, 'Akzentfarbe').locator('label').filter({ has: page.getByText('Orange', { exact: true }) }).click();
        await page.locator('label', { hasText: 'Farbig getönt' }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        const saved = await loadDesign();
        expect(saved).toMatchObject({ color: 'blue', accentColor: '#ff9800', background: 'colored' });

        await page.goto(SITE.contact);
        await expect(page.locator('body')).toHaveClass(/cayu-surface-colored/);
        const shown = await page.evaluate(() => ['tertiary-container', 'surface']
            .map(role => getComputedStyle(document.body).getPropertyValue(`--md-sys-color-${role}`).trim()));
        // "brand": the accent tiles in the accent colour itself, the page in the coloured surface
        expect(shown).toEqual(['#ff9800', saved.customPalettes['brand-colored'].surface]);

        // back to automatic: the preset palette again
        await page.goto('/admin/design');
        await colourGroup(page, 'Akzentfarbe').locator('label', { hasText: 'Automatisch' }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect((await loadDesign()).accentColor ?? null).toBeNull();
    } finally {
        await saveDesign(before);
    }
});

test('colourOfTheHeaderIsChosenApartFromTheBackground', async ({ page }) => {
    const before = await loadDesign();
    const looks = () => page.evaluate(() => {
        const style = (selector, property) => getComputedStyle(document.querySelector(selector))[property];
        return { header: style('.cayu-header', 'backgroundColor'), link: style('.cayu-header .cayu-header__brand', 'color'), page: style('body', 'backgroundColor') };
    });
    const choose = async (tone) => {
        await page.goto('/admin/design');
        await colourGroup(page, 'Farbe des Menüs').locator('label').filter({ has: page.getByText(tone, { exact: true }) }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        await page.goto(SITE.contact);
    };
    try {
        await saveDesign({ ...before, color: 'blue', scheme: 'vivid', background: 'white', headerTone: 'theme' });
        await page.goto(SITE.contact);
        const asInTheme = await looks();

        await choose('Hauptfarbe');
        expect((await loadDesign())).toMatchObject({ headerTone: 'primary', background: 'white' });
        const primary = await looks();
        expect(primary.header).not.toBe(asInTheme.header);
        expect(primary.link).toBe('rgb(255, 255, 255)');
        // the page itself stays as it was
        expect(primary.page).toBe(asInTheme.page);

        // another background: the header keeps its colour
        await saveDesign({ ...await loadDesign(), background: 'colored' });
        await page.goto(SITE.contact);
        const onColour = await looks();
        expect(onColour.page).not.toBe(primary.page);
        expect(onColour.header).toBe(primary.header);

        await saveDesign({ ...await loadDesign(), background: 'white' });
        await choose('Wie im Stil');
        expect(await looks()).toEqual(asInTheme);
    } finally {
        await saveDesign(before);
    }
});

test('everyColourOfTheHeaderIsAccessibleInEveryMenu', async ({ page }) => {
    test.setTimeout(300_000);
    const before = await loadDesign();
    const navs = ['top', 'centered', 'side', 'hamburger', 'panel'];
    const tones = ['white', 'tinted', 'primary', 'dark'];
    const found = {};
    try {
        // every colour with every menu, the styles taking turns
        for (const [index, { nav, headerTone }] of navs.flatMap(nav => tones.map(headerTone => ({ nav, headerTone }))).entries()) {
            const theme = THEMES[index % THEMES.length];
            const scheme = SCHEMES[index % SCHEMES.length];
            await saveDesign({ ...before, nav, headerTone, theme, scheme, color: 'amber', background: 'white', contactBar: true });
            for (const viewport of [{ width: 1280, height: 900 }, { width: 390, height: 844 }]) {
                await page.setViewportSize(viewport);
                await page.goto(SITE.contact);
                const menu = page.getByRole('navigation', { name: 'Hauptmenü' });
                if (!(await menu.getByRole('link', { name: 'Kontakt' }).first().isVisible())) {
                    await menu.getByText('Menü', { exact: true }).filter({ visible: true }).click();
                    await expect(menu.getByRole('link', { name: 'Kontakt' }).filter({ visible: true }).first()).toBeVisible();
                }
                found[`${theme} ${scheme} ${nav} ${headerTone} ${viewport.width}`] = await violations(page);
            }
        }
    } finally {
        await saveDesign(before);
    }
    expect(Object.entries(found).filter(([, problems]) => problems.length > 0)).toEqual([]);
});

test('headerLiesSeeThroughOnThePhotoAPageStartsWith', async ({ page }) => {
    test.setTimeout(300_000);
    const before = await loadDesign();
    // white: the worst photo for light text
    const photo = await uploadMedia('e2e-startbild.png', png(1600, 900, [255, 255, 255]), { de: 'Startbild' });
    const start = await createPageWith(uniqueSlug('e2e-startbild'), { de: { title: 'Startbild' } }, [{
        type: 'hero', id: 'h1', data: { heading: { de: 'Willkommen bei uns' }, text: { de: '<p>Schön, dass Sie da sind.</p>' }, image: photo.id },
        options: { imageStyle: 'cover', edge: 'wave' } }]);
    await publishPage(start.id);
    const path = `/${start.translations.de.slug}/`;
    const headerLook = () => page.locator('.cayu-header').evaluate((header) => {
        const { position, backgroundColor, color } = getComputedStyle(header);
        return { position, backgroundColor, color };
    });
    const measure = () => page.evaluate(() => {
        const box = selector => document.querySelector(selector).getBoundingClientRect();
        // the topmost layer in the middle of the header that is not its text: the hero with its photo
        const brand = box('.cayu-header__brand');
        const behind = document.elementsFromPoint(brand.left + brand.width / 2, brand.top + brand.height / 2);
        const hero = document.querySelector('.cayu-hero');
        return {
            photoReachesTheTop: box('.cayu-hero__backdrop').top <= 0,
            photoLiesOnTheHeader: behind.findIndex(element => hero.contains(element)) < behind.findIndex(element => element.matches('.cayu-header'))
                && behind.some(element => hero.contains(element)),
            menuCanBeClicked: behind[0].closest('.cayu-header__brand') !== null,
            textIsBelowTheHeader: box('.cayu-hero__heading').top >= box('.cayu-header').bottom,
            noSidewaysScrolling: document.documentElement.scrollWidth <= document.documentElement.clientWidth,
        };
    });
    const found = {};
    try {
        await saveDesign({ ...before, theme: 'klar', nav: 'top', headerTone: 'primary', headerOnPhoto: false, stickyHeader: true });
        await page.goto(SITE.contact);
        const inTheChosenColour = await headerLook();
        await page.goto('/admin/design');
        await page.getByText('Über dem Startbild durchsichtig', { exact: true }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect(await loadDesign()).toMatchObject({ headerOnPhoto: true, headerTone: 'primary' });
        // a page without such a photo keeps the chosen colour
        await page.goto(SITE.contact);
        expect(await headerLook()).toEqual(inTheChosenColour);

        const navs = ['top', 'centered', 'hamburger', 'panel'];
        for (const [index, { nav, theme }] of THEMES.flatMap(theme => navs.map(nav => ({ nav, theme }))).entries()) {
            // the contact bar and the colours taking turns
            await saveDesign({ ...before, nav, theme, headerTone: 'white', headerOnPhoto: true, stickyHeader: true, contactBar: index % 2 === 0, scheme: SCHEMES[index % SCHEMES.length] });
            for (const viewport of [{ width: 1280, height: 900 }, { width: 390, height: 844 }]) {
                await page.setViewportSize(viewport);
                await page.goto(path);
                const look = `${theme} ${nav} ${viewport.width}`;
                expect(await measure(), look).toEqual({
                    photoReachesTheTop: true, photoLiesOnTheHeader: true, menuCanBeClicked: true, textIsBelowTheHeader: true, noSidewaysScrolling: true });
                await expect(page.locator('.cayu-header'), look).toHaveCSS('position', 'static');
                found[look] = await violations(page);
            }
        }
    } finally {
        await saveDesign(before);
        await deletePage(start.id);
        await deleteMedia(photo.id);
    }
    expect(Object.entries(found).filter(([, problems]) => problems.length > 0)).toEqual([]);
});

test('shapeOfPhotosOfPeopleIsChosenInTheDesignAndWinsOverTheTheme', async ({ page }) => {
    const before = await loadDesign();
    // a team of its own: one person with a photo, one without — whatever the website has
    const medium = await uploadMedia('e2e-portrait-form.png', png(600, 600, [60, 120, 180]), { de: 'Anna Muster' });
    const team = await createPageWith(uniqueSlug('e2e-team-form'), { de: { title: 'Team' } }, [{
        type: 'team', id: 't1', data: { members: [{ name: 'Anna Muster', image: medium.id }, { name: 'Ben Beispiel' }] } }]);
    await publishPage(team.id);
    const path = `/${team.translations.de.slug}/`;
    try {
        // "Solide" draws them with small corners — a circle chosen here wins
        await saveDesign({ ...before, theme: 'solide', portraits: 'theme' });
        await page.goto('/admin/design');
        await colourGroup(page, 'Personenbilder').locator('label').filter({ has: page.getByText('Rund', { exact: true }) }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect((await loadDesign()).portraits).toBe('round');

        await page.goto(path);
        const photo = page.locator('.cayu-team__image').first();
        await expect(page.locator('body')).toHaveClass(/cayu-portraits-round/);
        await expect(photo).toHaveCSS('border-radius', '50%');

        await saveDesign({ ...before, theme: 'klar', portraits: 'square' });
        await page.goto(path);
        await expect(photo).toHaveCSS('border-radius', '0px');

        // as in the theme: no class, the theme's own shape
        await saveDesign({ ...before, theme: 'klar', portraits: 'theme' });
        await page.goto(path);
        await expect(page.locator('body')).not.toHaveClass(/cayu-portraits-/);

        // in the editor the member without a photo shows an empty image of the same shape
        await page.goto(`/admin/pages/${team.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');
        const radius = await frame.locator('img.cayu-team__image').first().evaluate(image => getComputedStyle(image).borderRadius);
        await expect(frame.locator('.cayu-edit-image-placeholder.cayu-team__image').first()).toHaveCSS('border-radius', radius);
    } finally {
        await saveDesign(before);
        await deletePage(team.id);
        await deleteMedia(medium.id);
    }
});

test('widthOfTheWebsiteIsChosenAndOnlyLargeScreensSeeIt', async ({ page }) => {
    // the pages and their running text get wider on large screens — in every style; small screens stay as they are
    const before = await loadDesign();
    const widths = async () => page.evaluate(() => ({
        page: document.querySelector('main .cayu-container').getBoundingClientRect().width,
        text: getComputedStyle(document.body).getPropertyValue('--cayu-text-width').trim(),
    }));
    try {
        await saveDesign({ ...before, width: 'normal' });
        await page.goto('/admin/design');
        await colourGroup(page, 'Breite der Website').locator('label').filter({ has: page.getByText('Breit', { exact: true }) }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect((await loadDesign()).width).toBe('wide');
        expect(await violations(page)).toEqual([]);

        await page.setViewportSize({ width: 2200, height: 1200 });
        for (const theme of THEMES) {
            for (const [width, rem, text] of [['normal', 72, '48rem'], ['wide', 90, '54rem'], ['wider', 120, '60rem']]) {
                await saveDesign({ ...before, theme, width });
                await page.goto('/');
                const found = await widths();
                // the container has the page width as its outer size (padding inside)
                expect(found.page, `${theme} ${width}`).toBe(rem * 16);
                expect(found.text, `${theme} ${width}`).toBe(text);
            }
        }
        // a laptop: the same, however wide the website may get
        await page.setViewportSize({ width: 1024, height: 800 });
        await saveDesign({ ...before, width: 'wider' });
        await page.goto('/');
        const wider = (await widths()).page;
        await saveDesign({ ...before, width: 'normal' });
        await page.goto('/');
        expect(wider).toBe((await widths()).page);
        await expect(page.locator('body')).not.toHaveClass(/cayu-width-/);
    } finally {
        await saveDesign(before);
    }
});

test('darkAccentTilesKeepTheirCardsReadable', async ({ page }) => {
    // a bright own colour "true to brand" with a dark accent (petrol): accent tiles get light text — cards on them
    // must keep their own colours (once their links were white on white)
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        for (const theme of THEMES) {
            for (const background of ['tinted', 'white']) {
                await saveDesign({ ...before, theme, background, color: 'custom', customColor: '#78dd58', scheme: 'brand',
                    accentColor: '#009688', customPalettes: palettes('#78dd58', '#009688') });
                await page.goto(setup.path);
                found[`${theme}/${background}`] = await violations(page);
            }
        }
        expect(Object.values(found).flat()).toEqual([]);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

test('quoteStarsStandOutOnEveryBackground', async ({ page }) => {
    // stars are graphics: at least 3:1 against what they stand on — on the page and on every tile, also when a dark
    // accent tile has light text
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        const designs = {
            standard: { color: 'blue', scheme: 'calm', accentColor: null },
            darkAccent: { color: 'custom', customColor: '#78dd58', scheme: 'brand', accentColor: '#009688',
                customPalettes: palettes('#78dd58', '#009688') },
        };
        for (const theme of THEMES) {
            for (const [name, design] of Object.entries(designs)) {
                await saveDesign({ ...before, theme, background: 'tinted', ...design });
                await page.goto(setup.path);
                const ratios = await page.locator('.cayu-quote__star').evaluateAll(stars => stars.map((star) => {
                    const rgb = (value) => value.match(/[\d.]+/g).slice(0, 3).map(Number);
                    const luminance = ([red, green, blue]) => [red, green, blue].map(channel => channel / 255)
                        .map(channel => (channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4))
                        .reduce((sum, channel, index) => sum + channel * [0.2126, 0.7152, 0.0722][index], 0);
                    let element = star;
                    let background = 'rgba(0, 0, 0, 0)';
                    while (element && /rgba\(.*, 0\)$|transparent/.test(background)) {
                        background = getComputedStyle(element).backgroundColor;
                        element = element.parentElement;
                    }
                    const [lighter, darker] = [luminance(rgb(getComputedStyle(star).stroke)), luminance(rgb(background))].sort((first, second) => second - first);
                    return (lighter + 0.05) / (darker + 0.05);
                }));
                expect(ratios.length).toBeGreaterThan(0);
                found[`${theme}/${name}`] = ratios.filter(ratio => ratio < 3).map(ratio => ratio.toFixed(2));
            }
        }
        expect(Object.values(found).flat()).toEqual([]);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

test('siteNameAndLogoAreChangedInTheHeaderOfAnyPage', async ({ page, request }) => {
    // they apply to every page — settings of the website, kept and put back here
    const site = await loadSite();
    const design = await loadDesign();
    const name = uniqueSlug('e2e-logo');
    const logo = await uploadMedia(`${name}.png`, png(400, 120, [30, 90, 160]), { de: 'Logo' });
    try {
        await saveDesign({ ...design, logoId: null, showName: true });
        const team = await findPageBySlug(SITE.team.replaceAll('/', ''));
        await page.goto(`/admin/pages/${team.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');

        const siteName = frame.getByRole('textbox', { name: 'Name der Website — gilt für alle Seiten' });
        await siteName.click();
        await siteName.press('ControlOrMeta+a');
        await siteName.pressSequentially('Praxis am Park');
        await expect.poll(async () => (await loadSite()).name).toBe('Praxis am Park');

        // no logo yet: "+ Logo" right there; the image chosen applies to the whole website
        await frame.getByRole('button', { name: 'Logo hinzufügen — gilt für alle Seiten' }).click();
        await page.getByRole('dialog', { name: 'Logo auswählen' }).getByRole('button', { name: new RegExp(name) }).click();
        await expect.poll(async () => (await loadDesign()).logoId).toBe(logo.id);
        await expect(frame.getByRole('button', { name: 'Logo ändern — gilt für alle Seiten' })).toBeVisible();
        const html = await (await request.get(SITE.contact)).text();
        expect(html).toContain('class="cayu-header__logo"');
        expect(html).toContain('<span class="cayu-header__name">Praxis am Park</span>');
    } finally {
        await saveSite(site);
        await saveDesign(design);
        await deleteMedia(logo.id);
    }
});

test('drawingUploadedAsLogoIsShownItselfAndBecomesTheIcon', async ({ page, request }) => {
    // the logo applies to every page — kept and put back here
    const design = await loadDesign();
    const name = uniqueSlug('e2e-logo-svg');
    const drawing = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 300 100"><script>alert(1)</script>'
        + '<rect width="300" height="100" fill="#1e5aa0" onclick="alert(2)"/><text x="150" y="60" text-anchor="middle" fill="#fff">CaYu</text></svg>';
    let logoId = null;
    try {
        await saveDesign({ ...design, logoId: null, showName: true });
        const team = await findPageBySlug(SITE.team.replaceAll('/', ''));
        await page.goto(`/admin/pages/${team.id}`);
        const frame = page.frameLocator('.cayu-editor__frame');

        // uploaded right in the choice of the logo: the browser draws its picture, the one new file is the choice
        await frame.getByRole('button', { name: 'Logo hinzufügen — gilt für alle Seiten' }).click();
        const picker = page.getByRole('dialog', { name: 'Logo auswählen' });
        await picker.getByLabel('Hochladen').setInputFiles({ name: `${name}.svg`, mimeType: 'image/svg+xml', buffer: Buffer.from(drawing) });
        await expect.poll(async () => (await loadDesign()).logoId).not.toBeNull();
        logoId = (await loadDesign()).logoId;
        const medium = await findMediaByName(`${name}.svg`);
        expect(medium.mimeType).toBe('image/svg+xml');
        expect(medium.variants).toEqual([480]);

        // on the website: the cleaned drawing itself in the header, and as the icon — once the website is built anew after the save
        await expect.poll(async () => (await request.get(SITE.contact)).text()).toContain(`src="/media/${logoId}/${name}.svg"`);
        const html = await (await request.get(SITE.contact)).text();
        expect(html).toContain('<link rel="icon" href="/favicon.svg" type="image/svg+xml">');
        const shown = await (await request.get(`/media/${logoId}/${name}.svg`)).text();
        expect(shown).toContain('fill="#1e5aa0"');
        expect(shown).not.toContain('alert');
        expect(await (await request.get('/favicon.svg')).text()).toContain('fill="#1e5aa0"');
        expect((await request.get('/favicon.ico')).status()).toBe(200);
    } finally {
        await saveDesign(design);
        if (logoId) {
            await deleteMedia(logoId);
        }
    }
});

test('everyThemeIsAccessibleOnEveryBackground', async ({ page }) => {
    test.setTimeout(240_000);
    const before = await loadDesign();
    const setup = await createAllComponentsPage();
    try {
        const found = {};
        for (const theme of THEMES) {
            for (const background of ['white', 'colored']) {
                for (const [color, scheme] of [['blue', 'calm'], ['yellow', 'brand'], ['green', 'vivid']]) {
                    await saveDesign({ ...before, theme, color, scheme, background });
                    await page.goto(setup.path);
                    await expect(page.locator('body')).toHaveClass(new RegExp(`cayu-surface-${background}`));
                    found[`${theme}/${background}/${color}`] = await violations(page);
                }
            }
        }
        expect(Object.values(found).flat()).toEqual([]);
    } finally {
        await saveDesign(before);
        await removeAllComponentsPage(setup);
    }
});

/** A group of the design page by its exact legend ("Farbe" and "Akzentfarbe" both have the same colours). */
function colourGroup(page, legend) {
    return page.locator('fieldset').filter({ has: page.locator('legend', { hasText: new RegExp(`^${legend}$`) }) });
}

/** The primary colour of a palette stylesheet, e.g. '#415f91'. */
function primaryOf(css) {
    return css.match(/--md-sys-color-primary: (#[0-9a-f]{6});/)[1];
}

/** '#415f91' as the browser reports it: 'rgb(65, 95, 145)'. */
function rgb(hex) {
    const [red, green, blue] = [1, 3, 5].map(offset => parseInt(hex.slice(offset, offset + 2), 16));
    return `rgb(${red}, ${green}, ${blue})`;
}

test('designPageDoesNotScrollAsAWhole', async ({ page }) => {
    // only the settings and the preview scroll — the page itself must not, or the view slides away
    await page.setViewportSize({ width: 1400, height: 800 });
    await page.goto('/admin/design');
    await expect(page.locator('.cayu-design__frame')).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollHeight)).toBeLessThanOrEqual(800);
});

test('colourMoodIsChosenInTheDesignAndReachesTheWebsite', async ({ page, request }) => {
    const before = await loadDesign();
    try {
        await saveDesign({ ...before, color: 'blue', scheme: 'calm' });
        await page.goto('/admin/design');
        await expect(page.getByRole('radio', { name: /^Ruhig/ })).toBeChecked();
        // the colour dot shows the primary colour the website really gets, not the seed
        const blueDot = colourGroup(page, 'Farbe').locator('.cayu-swatch__dot[class*="cayu-swatch--blue-"]');
        const calmCss = await (await request.get('/assets/design.css')).text();
        await expect(blueDot).toHaveCSS('background-color', rgb(primaryOf(calmCss)));
        await page.locator('label', { hasText: 'Lebendig' }).click();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();
        expect((await loadDesign()).scheme).toBe('vivid');
        // the vivid blue of M3 Vibrant reaches the website — and the dot
        const css = await (await request.get('/assets/design.css')).text();
        expect(css).toContain('M3 Vibrant');
        await expect(blueDot).toHaveCSS('background-color', rgb(primaryOf(css)));
        expect(await violations(page)).toEqual([]);
    } finally {
        await saveDesign(before);
    }
});

test('ownColourIsChosenWithThePickerAndReachesTheWebsite', async ({ page, request }) => {
    const before = await loadDesign();
    try {
        await saveDesign({ ...before, color: 'blue', scheme: 'calm' });
        await page.goto('/admin/design');
        // the last swatch: its dot is the colour picker
        const picker = page.getByLabel('Eigene Farbe auswählen');
        await picker.fill('#00897b');
        await expect(colourGroup(page, 'Farbe').locator('.cayu-swatch--custom')).toHaveClass(/cayu-swatch--selected/);
        await expect(page.getByRole('radio', { name: 'Eigene' })).toBeChecked();
        expect(await violations(page)).toEqual([]);
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();

        const saved = await loadDesign();
        expect(saved).toMatchObject({ color: 'custom', customColor: '#00897b' });
        const css = await (await request.get('/assets/design.css')).text();
        expect(css).toContain('Own colour');
        expect(css).toContain(`--md-sys-color-primary: ${saved.customPalettes.calm.primary};`);
        // on the picker lies the primary colour the website really gets
        await expect(page.locator('.cayu-swatch__shown')).toHaveCSS('background-color', rgb(saved.customPalettes.calm.primary));

        // back to a preset colour and again to the own one: it is still there
        await colourGroup(page, 'Farbe').locator('label', { hasText: 'Grün' }).click();
        await page.getByRole('radio', { name: 'Eigene' }).check({ force: true });
        await expect(picker).toHaveValue('#00897b');
    } finally {
        await saveDesign(before);
    }
});

test('themeIsChosenInTheDesignAndReachesTheWebsite', async ({ page, request }) => {
    const before = await loadDesign();
    try {
        // from a known start — the installation may use any theme
        await saveDesign({ ...before, theme: 'klar' });
        await page.goto('/admin/design');
        await expect(page.getByRole('radio', { name: /^Klar/ })).toBeChecked();
        await page.locator('label', { hasText: 'Solide' }).click();
        await expect(page.getByRole('radio', { name: /^Solide/ })).toBeChecked();
        await page.getByRole('button', { name: 'Übernehmen' }).click();
        await expect(page.getByText('Das Design ist übernommen — auch auf der Website.')).toBeVisible();

        const css = await (await request.get('/assets/theme.css')).text();
        expect(css).toContain('Theme "Solide"');
        await page.goto('/');
        const header = await page.locator('.cayu-header').evaluate(el => getComputedStyle(el).borderBottomWidth);
        expect(header).toBe('4px');
    } finally {
        await saveDesign(before);
    }
});

// site-wide: switched on, the AI check is offered before every publishing
test('aiCheckIsOffUntilSwitchedOnAndSaysWhatGoesWhereBeforeAnythingIsSent', async ({ page }) => {
    const before = await loadAiSettings();
    const created = await createPageWith(uniqueSlug('ki'), { de: { title: 'KI-Probe' } },
        [{ type: 'text', id: 't', data: { text: { de: '<p>Bitte bringen Sie das Formular mit.</p>' } } }]);
    try {
        await page.goto('/admin/accessibility');
        const settings = page.getByRole('region', { name: 'KI-Prüfung' });
        await expect(settings.getByText('Antworten aus Formularen')).toBeVisible();
        await expect(page.getByRole('region', { name: 'Seiten mit KI prüfen' })).toHaveCount(0);
        // the service fills in its address and a model to start with
        await settings.getByLabel('Dienst').selectOption({ label: 'Anthropic (Claude)' });
        await expect(settings.getByLabel('Adresse')).toHaveValue('https://api.anthropic.com');
        await expect(settings.getByLabel('Modell')).toHaveValue('claude-opus-5-5');
        await settings.getByLabel('KI-Prüfung einschalten').check();
        await settings.getByLabel('Schlüssel (API-Key)').fill('sk-probe');
        await settings.getByRole('button', { name: 'Speichern' }).click();
        await expect(settings.getByText('Gespeichert.', { exact: true })).toBeVisible();
        await expect(settings.getByText('Ein Schlüssel ist gespeichert.')).toBeVisible();
        await expect(settings.getByLabel('Schlüssel (API-Key)')).toHaveValue('');
        expect(await violations(page)).toEqual([]);

        // before publishing: offered, and nothing is sent before "Check now"
        await page.goto(`/admin/pages/${created.id}`);
        await expect(page.getByRole('button', { name: 'Mit KI prüfen' })).toBeVisible();
        await page.getByRole('button', { name: 'Veröffentlichen' }).click();
        const offer = page.getByRole('dialog', { name: 'Bevor die Seite online geht' });
        await expect(offer).toContainText('Die automatische Prüfung hat nichts gefunden.');
        await offer.getByRole('button', { name: 'Vorher mit KI prüfen' }).click();
        const ai = page.getByRole('dialog', { name: 'Mit KI prüfen' });
        await expect(ai).toContainText('Der Text dieser Seite geht an Anthropic (Claude) (claude-opus-5-5). Fotos gehen nicht mit.');
        expect(await violations(page)).toEqual([]);
        await ai.getByRole('button', { name: 'Zurück zur Seite' }).click();
        await expect(ai).toHaveCount(0);
        expect((await loadPage(created.id)).status).not.toBe('PUBLISHED');
    } finally {
        await saveAiSettings({ ...before, apiKey: '' });
        await deletePage(created.id);
    }
});

// the country of the website (settings): found by typing, filled in with what CaYu suggests (its time zone too), changed where it has nothing to suggest
test('countryIsFoundByTypingFilledInWithTheSuggestionAndSaved', async ({ page, request }) => {
    const before = await (await request.get('/api/admin/settings/country')).json();
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'Land' });
        const choice = section.getByRole('combobox', { name: 'Land' });

        // typing searches among all countries — the open list is accessible too
        await choice.click();
        await choice.fill('Vereinigte St');
        await expect(section.getByRole('option', { name: 'Vereinigte Staaten' })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await section.getByRole('option', { name: 'Vereinigte Staaten' }).click();

        // what CaYu suggests for it: calling code, no trunk prefix, city before the postal code
        await expect(section.getByLabel('Ländervorwahl')).toHaveValue('+1');
        await expect(section.getByLabel('Ziffer vor der Vorwahl im Inland')).toHaveValue('');
        await expect(section.getByLabel('Adresse', { exact: true })).toHaveValue('CITY_FIRST');
        // its main time zone, with the hint that the USA have several; another one of them is found by typing
        const zone = section.getByRole('combobox', { name: 'Zeitzone' });
        await expect(zone).toHaveValue('America/New York');
        await expect(section.getByText(/^Dieses Land hat mehrere Zeitzonen/)).toBeVisible();
        await zone.click();
        await zone.fill('Chicago');
        await expect(section.getByRole('option', { name: /America\/Chicago/ })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await section.getByRole('option', { name: /America\/Chicago/ }).click();
        await expect(section.getByText(/^Dort ist es jetzt/)).toBeVisible();
        // saved by Enter in a field, as with the keyboard — the sticky save bar of the settings above may cover the button
        await section.getByLabel('Ländervorwahl').press('Enter');
        await expect(section.getByText('Gespeichert: Vereinigte Staaten. Die Website wird neu erstellt.')).toBeVisible();
        expect(await (await request.get('/api/admin/settings/country')).json())
            .toMatchObject({ code: 'US', phone: { countryCode: '+1', trunkPrefix: '' }, addressOrder: 'CITY_FIRST', timeZone: 'America/Chicago' });

        // a country CaYu has no suggestion for: the people fill it in
        await choice.click();
        await choice.fill('Japan');
        await section.getByRole('option', { name: 'Japan' }).click();
        await expect(section.getByText(/^Für dieses Land gibt es keinen Vorschlag/)).toBeVisible();
        await expect(section.getByLabel('Ländervorwahl')).toHaveValue('');
        await section.getByLabel('Ländervorwahl').fill('+81');
        await section.getByLabel('Ziffer vor der Vorwahl im Inland').fill('0');
        await section.getByLabel('Ländervorwahl').press('Enter');
        await expect(section.getByText(/^Gespeichert: Japan/)).toBeVisible();
        // no suggestion, but its time zone all the same
        expect(await (await request.get('/api/admin/settings/country')).json()).toMatchObject({ code: 'JP', phone: { countryCode: '+81', trunkPrefix: '0' }, timeZone: 'Asia/Tokyo' });
    } finally {
        await request.put('/api/admin/settings/country', { data: before });
    }
});

/*
 * A new version of the website beside the one online: started from "Website-Vorlagen", the admin starts empty while the website outside stays as it
 * is; put aside, the website online comes back in the admin and the new version is kept as an own template. Only start → back here: going online
 * replaces the website (covered by SiteVersionTest in core).
 */
test('aNewVersionIsTriedWhileTheWebsiteStaysOnlineAndPutAsideAgain', async ({ page, request }) => {
    const slug = uniqueSlug('fassung-alt');
    const old = await createPage(slug, 'Bisherige Seite');
    await publishPage(old.id);
    const keptTemplates = async () => (await (await request.get('/api/admin/site-templates')).json()).templates
        .filter(template => template.own && template.name.startsWith('Neue Fassung vom'));
    const before = (await keptTemplates()).map(template => template.key);
    try {
        await page.goto('/admin/site-templates');
        const start = page.getByRole('region', { name: 'Neue Fassung ausprobieren' }).or(page.locator('section[aria-labelledby="cayu-site-version-start"]'));
        await expect(start).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await start.getByRole('button', { name: 'Neue Fassung anfangen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Neue Fassung anfangen' }).click();

        // the admin shows the new, empty version — and says on every page that outside nothing changed
        const banner = page.getByRole('region', { name: 'Neue Fassung' });
        await expect(banner).toContainText('Sie arbeiten an einer neuen Fassung');
        await expect(page.getByRole('heading', { name: 'Womit möchten Sie anfangen?' })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        expect((await request.get(`/${slug}/`)).status()).toBe(200);
        await page.goto('/admin/pages');
        await expect(banner).toBeVisible();

        await banner.getByRole('button', { name: 'Verwerfen und zurück' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Verwerfen und zurück' }).click();
        await expect(banner).toHaveCount(0);
        expect((await (await request.get(`/api/admin/pages/${old.id}`)).json()).status).toBe('PUBLISHED');
        expect((await request.get(`/${slug}/`)).status()).toBe(200);
    } finally {
        const status = await (await request.get('/api/admin/site-version')).json();
        if (status.started) {
            await request.post('/api/admin/site-version/back', { data: { name: 'Neue Fassung vom Test' } });
        }
        for (const template of await keptTemplates()) {
            if (!before.includes(template.key)) {
                await request.delete(`/api/admin/site-templates/${template.key}`);
            }
        }
        await deletePage(old.id);
    }
});

/**
 * The website as it is, to bring back after a test that replaces it (the Docker has no webhooks whose secret would be lost). Not while a new version
 * is worked on: the export would be that version, and bringing it back would put it over the website online — the test stops before it touches
 * anything (that happened once: put the new version aside or online first).
 */
async function keptWebsite(request) {
    const status = await (await request.get('/api/admin/site-version')).json();
    if (status.started) {
        throw new Error('A new version of the website is worked on in this Docker — put it online or aside before these tests, they would replace it.');
    }
    const response = await request.get('/api/admin/export?revisions=true');
    expect(response.status()).toBe(200);
    return response.body();
}

async function websiteBack(request, zip) {
    const status = await (await request.get('/api/admin/site-version')).json();
    if (status.started) {
        await request.post('/api/admin/site-version/back', { data: { name: 'Neue Fassung vom Test' } });
        // the version put aside became a template: not wanted, the test made it
        for (const template of (await (await request.get('/api/admin/site-templates')).json()).templates) {
            if (template.own && template.name === 'Neue Fassung vom Test') {
                await request.delete(`/api/admin/site-templates/${template.key}`);
            }
        }
    }
    const response = await request.post('/api/admin/import/cayu', { multipart: { file: { name: 'export.zip', mimeType: 'application/zip', buffer: zip } } });
    expect(response.status()).toBe(200);
}

/* An export brought in through the settings page: the website afterwards is the one of the file, the report says what came in. */
test('anExportIsBroughtInThroughTheSettingsAndTheWebsiteIsTheOneOfTheFile', async ({ page, request }) => {
    const kept = await keptWebsite(request);
    const slug = uniqueSlug('aus-dem-export');
    const page1 = await createPage(slug, 'Aus dem Export');
    await publishPage(page1.id);
    const exported = await keptWebsite(request);
    const { name } = await loadSite();
    // afterwards a page the file does not have
    const later = await createPage(uniqueSlug('spaeter'), 'Später');
    try {
        await page.goto('/admin/settings');
        // typed but not saved: the website of the file replaces it, too
        await page.getByLabel('Name der Website').fill('Noch nicht gespeichert');
        const section = page.getByRole('region', { name: 'Export einspielen' });
        await section.getByLabel('Export-Datei (.zip)').setInputFiles({ name: 'export.zip', mimeType: 'application/zip', buffer: exported });
        await section.getByRole('button', { name: 'Export einspielen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Ersetzen' }).click();

        await expect(page.getByText(/^Eingespielt: \d+ Seiten und Beiträge/)).toBeVisible({ timeout: 30_000 });
        await expect(page.getByLabel('Name der Website')).toHaveValue(name);
        expect(await violations(page)).toEqual([]);
        expect((await request.get(`/api/admin/pages/${page1.id}`)).status()).toBe(200);
        expect((await request.get(`/api/admin/pages/${later.id}`)).status()).toBe(404);
        expect((await request.get(`/${slug}/`)).status()).toBe(200);
    } finally {
        await websiteBack(request, kept);
    }
});

/* A broken file changes nothing and says so. */
test('aFileThatIsNoExportIsRefusedAndNothingChanges', async ({ page, request }) => {
    const slug = uniqueSlug('bleibt');
    const kept = await createPage(slug, 'Bleibt');
    try {
        await page.goto('/admin/settings');
        const section = page.getByRole('region', { name: 'Export einspielen' });
        await section.getByLabel('Export-Datei (.zip)').setInputFiles({ name: 'kaputt.zip', mimeType: 'application/zip', buffer: Buffer.from('kein zip') });
        await section.getByRole('button', { name: 'Export einspielen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Ersetzen' }).click();
        await expect(section.getByText('Diese Datei ist kein Export dieses Systems')).toBeVisible();
        expect((await request.get(`/api/admin/pages/${kept.id}`)).status()).toBe(200);
    } finally {
        await deletePage(kept.id);
    }
});

/* A new version put online: its pages outside, the old ones gone — the website of the Docker brought back afterwards. */
test('aNewVersionIsPutOnlineAndReplacesTheWebsiteOutside', async ({ page, request }) => {
    const oldSlug = uniqueSlug('fassung-vorher');
    const old = await createPage(oldSlug, 'Vorher');
    await publishPage(old.id);
    // with the old page: it must be back outside afterwards
    const kept = await keptWebsite(request);
    try {
        expect((await request.post('/api/admin/site-version')).status()).toBe(200);
        const newSlug = uniqueSlug('fassung-neu');
        await createPage(newSlug, 'Neu');
        // not outside before it goes online
        expect((await request.get(`/${newSlug}/`)).status()).toBe(404);

        await page.goto('/admin/pages');
        const banner = page.getByRole('region', { name: 'Neue Fassung' });
        await banner.getByRole('button', { name: 'Diese Fassung online stellen' }).click();
        await page.getByRole('alertdialog').getByRole('button', { name: 'Diese Fassung online stellen' }).click();

        await expect(banner).toHaveCount(0, { timeout: 30_000 });
        expect((await (await request.get('/api/admin/site-version')).json()).started).toBe(false);
        expect((await request.get(`/${newSlug}/`)).status()).toBe(200);
        expect((await request.get(`/${oldSlug}/`)).status()).toBe(404);
    } finally {
        await websiteBack(request, kept);
        expect((await request.get(`/${oldSlug}/`)).status()).toBe(200);
        await deletePage(old.id);
    }
});

/*
 * The school template applied as a whole website and put online — in a new version, so the website of the Docker comes back afterwards: the basics
 * go in everywhere, start and contact have their Leichte Sprache, nothing gets an accessibility hint, every page outside is accessible.
 */
test('theSchoolTemplateMakesAWholeAccessibleWebsiteWithLeichteSprache', async ({ page, request }) => {
    const kept = await keptWebsite(request);
    try {
        expect((await request.post('/api/admin/site-version')).status()).toBe(200);
        const basics = { name: 'Grundschule Am Testweg', street: 'Testweg 1', postalCode: '10115', city: 'Berlin', phone: '030 1234567',
            email: 'sekretariat@example.org' };
        expect((await request.post('/api/admin/site-templates/schule/apply', { data: basics })).status()).toBe(200);

        const pages = await (await request.get('/api/admin/pages')).json();
        expect(pages.length).toBeGreaterThanOrEqual(12);
        const easy = [];
        for (const found of pages) {
            const full = await (await request.get(`/api/admin/pages/${found.id}`)).json();
            if (full.translations['de-x-easy']) {
                easy.push(full.translations.de.slug);
            }
        }
        expect(easy).toEqual(expect.arrayContaining(['kontakt']));
        expect(easy.length).toBeGreaterThanOrEqual(2);
        const hints = (await (await request.get('/api/admin/accessibility')).json()).filter(view => view.hints.length > 0);
        expect(hints.map(view => `${view.slug} ${view.view}: ${JSON.stringify(view.hints)}`)).toEqual([]);

        // online as people would put it: every complete page, then each one outside as visitors see it
        expect((await request.post('/api/admin/site-version/online')).status()).toBe(200);
        const sitemap = await (await request.get('/sitemap.xml')).text();
        const addresses = [...sitemap.matchAll(/<loc>https?:\/\/[^/]+([^<]*)<\/loc>/g)].map(match => match[1]);
        expect(addresses.some(address => address.includes('leichte-sprache'))).toBe(true);
        for (const address of addresses) {
            await page.goto(address);
            await expect(page.locator('body'), address).toContainText('Grundschule Am Testweg');
            expect(await violations(page), address).toEqual([]);
        }
    } finally {
        await websiteBack(request, kept);
    }
});

/*
 * The colour of the old website: a block theme keeps it in its styles ("wp_global_styles"), the import report shows it and takes it over as the own
 * colour of the design — computed and checked like one chosen under "Design". The website of the Docker comes back afterwards.
 */
test('theColourOfTheOldWordPressWebsiteIsTakenOverForTheDesign', async ({ page, request }) => {
    const kept = await keptWebsite(request);
    // in a new version: there the export goes in, and the colour is for the website (outside one it would become a template)
    expect((await request.post('/api/admin/site-version')).status()).toBe(200);
    const tag = uniqueSlug('farbe');
    const xml = `<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:wp="https://wordpress.org/export/1.2/"><channel>
  <wp:base_blog_url>https://verein-alt.invalid</wp:base_blog_url>
  <item><title>${tag} Start</title><content:encoded><![CDATA[<p>Willkommen.</p>]]></content:encoded>
    <wp:post_id>1</wp:post_id><wp:status>publish</wp:status><wp:post_type>page</wp:post_type></item>
  <item><title>Custom Styles</title><wp:post_id>2</wp:post_id><wp:status>publish</wp:status><wp:post_type>wp_global_styles</wp:post_type>
    <content:encoded><![CDATA[{"settings":{"color":{"palette":{"theme":[{"slug":"base","color":"#FFFFFF"},{"slug":"accent","color":"#1D4ED8"}]}}}}]]></content:encoded></item>
</channel></rss>`;
    try {
        await page.goto('/admin/site-templates');
        await page.getByRole('button', { name: 'Aus WordPress importieren' }).click();
        const dialog = page.getByRole('dialog', { name: 'Aus WordPress importieren' });
        await dialog.getByLabel('Export-Datei (.xml)').setInputFiles({ name: 'export.xml', mimeType: 'text/xml', buffer: Buffer.from(xml) });
        await dialog.getByRole('button', { name: 'Importieren' }).click();

        const report = page.getByRole('dialog', { name: 'Import abgeschlossen' });
        await expect(report).toContainText('Farbe Ihrer alten Website: #1d4ed8');
        expect(await violations(page)).toEqual([]);
        await report.getByRole('button', { name: 'Diese Farbe übernehmen' }).click();
        await expect(report.getByRole('status')).toContainText('Übernommen');

        const design = await (await request.get('/api/admin/settings/design')).json();
        expect(design.color).toBe('custom');
        expect(design.customColor).toBe('#1d4ed8');
    } finally {
        await websiteBack(request, kept);
    }
});

/*
 * Moving over from WordPress: the export becomes an own website template — the website stays as it is (put aside for a moment, so this test runs
 * alone). The report names what was left out; the template is looked at like any other.
 */
test('wordPressExportBecomesATemplateAndTheWebsiteStays', async ({ page, request }) => {
    // own titles per run — the browsers run in parallel on the same site
    const tag = uniqueSlug('wp');
    const xml = fs.readFileSync(WORDPRESS_EXPORT, 'utf8').replaceAll('<title><![CDATA[', `<title><![CDATA[${tag} `);
    const pagesBefore = (await (await request.get('/api/admin/pages')).json()).length;
    const templatesBefore = (await (await request.get('/api/admin/site-templates')).json()).templates.map(template => template.key);
    try {
        // with the other ways to bring something in, on the page of the website templates
        await page.goto('/admin/site-templates');
        await page.getByRole('button', { name: 'Aus WordPress importieren' }).click();
        const dialog = page.getByRole('dialog', { name: 'Aus WordPress importieren' });
        await expect(dialog).toContainText('Ihre Website hier bleibt, wie sie ist');
        await dialog.getByLabel('Export-Datei (.xml)').setInputFiles({ name: 'export.xml', mimeType: 'text/xml', buffer: Buffer.from(xml) });
        expect(await violations(page)).toEqual([]);
        await dialog.getByRole('button', { name: 'Importieren' }).click();

        const report = page.getByRole('dialog', { name: 'Import abgeschlossen' });
        await expect(report).toContainText('Übernommen: 2 Seiten, 1 Beiträge und 0 Bilder — alle als Entwurf.');
        await expect(report).toContainText('Als Vorlage gespeichert. Ihre Website ist unverändert.');
        await expect(report.getByRole('listitem').filter({ hasText: `„${tag} Über uns“: Shortcode [contact-form-7] entfernt` })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        // the website itself got nothing
        expect((await (await request.get('/api/admin/pages')).json()).length).toBe(pagesBefore);

        // the template, as any other, to look at
        await report.getByRole('link', { name: 'Vorlage ansehen' }).click();
        await expect(page).toHaveURL(/\/admin\/site-templates\/[a-z0-9-]+$/);
        await expect(page.frameLocator('.cayu-template-preview__frame').locator('body')).toContainText(`${tag}`);
    } finally {
        for (const template of (await (await request.get('/api/admin/site-templates')).json()).templates) {
            // only the one made here
            if (template.own && !templatesBefore.includes(template.key)) {
                await request.delete(`/api/admin/site-templates/${template.key}`);
            }
        }
    }
});

// Ticket #20: own CSS on a page of its own beside the design — checked when saved, shown in the preview before, loaded by the website after the theme
test('ownCssIsCheckedPreviewedAndLoadedAfterTheTheme', async ({ page, request }) => {
    // every page is checked with axe-core twice on the accessibility page
    test.setTimeout(180000);
    const before = await loadCustomCss();
    // a width no theme uses, so the preview shows it is this rule
    const rule = '.cayu-main { border-top: 7px solid rgb(1, 2, 3); }';
    try {
        await saveCustomCss({ css: '', active: false });
        await page.goto('/admin/design');
        await expect(page.getByText('Ausgeschaltet. Nur für Fachleute, die CSS kennen.')).toBeVisible();
        await page.getByRole('link', { name: 'Eigenes CSS bearbeiten' }).click();
        await expect(page).toHaveURL(/\/admin\/design\/css$/);
        await expect(page.getByRole('heading', { name: 'Eigenes CSS (für Fachleute)' })).toBeVisible();
        await expect(page.locator('.cayu-design__frame')).toBeVisible();
        expect(await violations(page)).toEqual([]);

        // Tab indents inside the field, Escape and then Tab leave it
        const field = page.getByLabel('CSS', { exact: true });
        await field.click();
        await page.keyboard.press('Tab');
        await expect(field).toHaveValue('    ');
        await page.keyboard.press('Escape');
        await page.keyboard.press('Tab');
        await expect(field).not.toBeFocused();

        // a rule that loads something from elsewhere: refused with its line, the cursor goes there
        await field.fill(`${rule}\n@import 'fremd.css';`);
        await page.getByLabel('Eigenes CSS verwenden').check();
        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText('Zeile 2: „@import“ ist nicht erlaubt.', { exact: false })).toBeVisible();
        await expect(field).toBeFocused();
        expect((await request.get('/assets/custom.css')).status()).toBe(404);

        // shown in the preview before it is saved
        await field.fill(rule);
        await page.getByRole('button', { name: 'Vorschau aktualisieren' }).click();
        const main = page.frameLocator('.cayu-design__frame').locator('.cayu-main');
        await expect.poll(() => main.evaluate((element) => getComputedStyle(element).borderTopWidth)).toBe('7px');
        // checked with axe-core in the preview: a border changes nothing for accessibility
        const check = page.getByRole('region', { name: 'Prüfung der Barrierefreiheit' });
        await expect(check.getByText('Ihr CSS bringt auf dieser Seite keine neuen Probleme.')).toBeVisible({ timeout: 20000 });
        // light grey text on the light page: too little contrast, named with its place and numbers — only shown, saving is not stopped
        await field.fill(`${rule}\n.cayu-page-title, .cayu-text p { color: #c8c8c8; }`);
        await page.getByRole('button', { name: 'Vorschau aktualisieren' }).click();
        await expect(check.getByText(/Neue Probleme durch Ihr CSS auf dieser Seite: \d+/)).toBeVisible({ timeout: 20000 });
        await expect(check.getByRole('listitem').filter({ hasText: /Kontrast 1,\d:1, nötig 4,5:1|Kontrast 1:1, nötig 4,5:1/ }).first()).toBeVisible();
        await field.fill(rule);
        await page.getByRole('button', { name: 'Vorschau aktualisieren' }).click();
        await expect(check.getByText('Ihr CSS bringt auf dieser Seite keine neuen Probleme.')).toBeVisible({ timeout: 20000 });

        await page.getByRole('button', { name: 'Speichern' }).click();
        await expect(page.getByText('Gespeichert. Die Website nutzt jetzt Ihr eigenes CSS.')).toBeVisible();
        expect(await (await request.get('/assets/custom.css')).text()).toBe(rule);
        const home = await (await request.get('/')).text();
        expect(home.indexOf('/assets/custom.css?v=')).toBeGreaterThan(home.indexOf('/assets/theme.css?v='));

        // leaving with changes not saved asks first
        await field.fill(`${rule}\n.cayu-footer { }`);
        await page.getByRole('link', { name: '← Zurück zu Design' }).click();
        const leave = page.getByRole('alertdialog', { name: 'Änderungen verwerfen?' });
        await leave.getByRole('button', { name: 'Abbrechen' }).click();
        await expect(page).toHaveURL(/\/admin\/design\/css$/);
        await page.getByRole('link', { name: '← Zurück zu Design' }).click();
        await page.getByRole('alertdialog', { name: 'Änderungen verwerfen?' }).getByRole('button', { name: 'Verlassen' }).click();
        await expect(page).toHaveURL(/\/admin\/design$/);
        await expect(page.getByText('Eingeschaltet: Die Website nutzt Ihr eigenes CSS.')).toBeVisible();
        // what was saved stays
        expect(await (await request.get('/assets/custom.css')).text()).toBe(rule);

        // the accessibility page checks every page with the CSS saved: a harmless one adds nothing …
        await page.goto('/admin/accessibility');
        const card = page.getByRole('region', { name: 'Eigenes CSS' });
        await card.getByRole('button', { name: 'Alle Seiten mit eigenem CSS prüfen' }).click();
        await expect(card.getByText(/Ihr CSS bringt auf keiner der \d+ Seiten neue Probleme\./)).toBeVisible({ timeout: 60000 });
        // the mouse away from the button: under it a tonal button has less contrast (a finding of its own, outside ticket #20)
        await page.mouse.move(0, 0);
        expect(await violations(page)).toEqual([]);
        // … light grey text is found on the pages, with its place
        await saveCustomCss({ css: '.cayu-page-title, .cayu-text p { color: #c8c8c8; }', active: true });
        await page.reload();
        await card.getByRole('button', { name: 'Alle Seiten mit eigenem CSS prüfen' }).click();
        await expect(card.getByText(/Neue Probleme durch Ihr CSS: \d+, auf \d+ Seiten\./)).toBeVisible({ timeout: 60000 });
        await expect(card.getByRole('listitem').filter({ hasText: 'nötig 4,5:1' }).first()).toBeVisible();
        // back to the own CSS from here: the page was open before in this tab — its preview must come again
        await card.getByRole('link', { name: 'Eigenes CSS bearbeiten' }).click();
        await expect(page.frameLocator('.cayu-design__frame').locator('.cayu-main')).toBeVisible();
        await page.goto('/admin/accessibility');
        // switched off: no card, nothing to check
        await saveCustomCss({ css: '', active: false });
        await page.reload();
        await expect(page.getByRole('heading', { name: 'Barrierefreiheit', level: 1 })).toBeVisible();
        await expect(card).toHaveCount(0);
    } finally {
        await saveCustomCss(before);
    }
});
