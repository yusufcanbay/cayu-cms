/*
 * The pictures of the user guide: walks through a new, empty installation as its first person does — setup code, passkey, template, editor,
 * going online — and photographs each step. Only for an installation made for this (scripts/handbook.sh): it fills the website.
 * A step that no longer works ends the script: then the guide would describe something the admin does not have any more.
 */
import { chromium } from '@playwright/test';

const { HANDBOOK_URL: BASE, HANDBOOK_CODE: CODE, HANDBOOK_OUT: OUT } = process.env;

/** An invented café; example domains never belong to anyone (RFC 2606). */
const CAFE = { Name: 'Café Morgenrot', Straße: 'Musterstraße 12', PLZ: '10115', Ort: 'Berlin', Telefon: '030 1234567', 'E-Mail': 'hallo@cafe-morgenrot.example' };
/** Shown in the picture instead of the real code: same form (16 letters and digits). */
const EXAMPLE_CODE = 'ABCD2345EFGH6789';

const SIGN_IN_SIZE = { width: 1100, height: 760 };
const ADMIN_SIZE = { width: 1280, height: 860 };
const EDITOR_SIZE = { width: 1440, height: 800 };
/** From the café template: the block with a text and a picture (data-cayu-block holds a generated id, so it is found by its text). */
const BAKING_TEXT = 'Unsere Kuchen backen';
const PHONE_SIZE = { width: 390, height: 780 };
/** About 1700 pixels for the usual width: sharp on paper, the PDF still small enough for a mail. */
const SHARPNESS = 1.35;
const JPEG_QUALITY = 82;
/** Milliseconds until dialogs, panels and pictures have come to rest. */
const SETTLE = 1200;
/** Creating a website from a template and publishing take longer than a click. */
const SLOW_STEP = 40_000;
/** Anything else that takes longer is a step that no longer fits the admin. */
const STEP = 10_000;

const browser = await chromium.launch();
const context = await browser.newContext({ locale: 'de-DE', viewport: SIGN_IN_SIZE, deviceScaleFactor: SHARPNESS });
context.setDefaultTimeout(STEP);
const page = await context.newPage();

async function shot(name) {
    await page.waitForTimeout(SETTLE);
    await page.screenshot({ path: `${OUT}/${name}.jpg`, type: 'jpeg', quality: JPEG_QUALITY });
    console.log(`  ${name}`);
}

const button = (name) => page.getByRole('button', { name, exact: true });

async function open(path) {
    await page.goto(`${BASE}/admin/${path}`);
    await page.locator('h1').first().waitFor();
}

/** The page in the editor; returns the frame that holds it. */
async function edit(title) {
    await open('pages');
    await page.getByRole('link', { name: title, exact: true }).last().click();
    const frame = page.frameLocator('.cayu-editor__frame');
    await frame.locator('main').waitFor();
    return frame;
}

const bakingBlock = (frame) => frame.locator('[data-cayu-block]').filter({ hasText: BAKING_TEXT }).last();

/** A passkey without a person: the browser confirms by itself. */
async function virtualPasskey() {
    const devtools = await context.newCDPSession(page);
    await devtools.send('WebAuthn.enable');
    await devtools.send('WebAuthn.addVirtualAuthenticator', { options: { protocol: 'ctap2', transport: 'internal', hasResidentKey: true,
        hasUserVerification: true, isUserVerified: true, automaticPresenceSimulation: true } });
}

async function setUp() {
    await virtualPasskey();
    await page.goto(`${BASE}/admin/`);
    await page.getByLabel('Einrichtungs-Code').fill(EXAMPLE_CODE);
    await page.getByLabel('Ihr Name').fill('Maria Muster');
    await shot('01-code');
    await page.getByLabel('Einrichtungs-Code').fill(CODE);
    await button('Weiter').click();
    await button('Passkey einrichten').waitFor();
    await shot('02-passkey');
    await button('Passkey einrichten').click();
    await page.getByText('Womit möchten Sie anfangen?').waitFor();
}

async function chooseTemplate() {
    await page.setViewportSize(ADMIN_SIZE);
    await shot('03-vorlagen');
    await page.getByRole('button', { name: /Diese Vorlage nehmen.*Café/ }).click();
    for (const [label, value] of Object.entries(CAFE)) {
        await page.getByLabel(new RegExp(`^${label}`)).first().fill(value);
    }
    await shot('04-angaben');
    await button('Website anlegen').click();
    await page.getByText('Ihre Website ist angelegt').waitFor({ timeout: SLOW_STEP });
    await shot('05-seiten');
}

async function editor() {
    await page.setViewportSize(EDITOR_SIZE);
    const frame = await edit('Willkommen');
    await shot('06-editor');
    await button('Baustein einfügen').click();
    await page.getByRole('dialog', { name: 'Baustein einfügen' }).waitFor();
    await shot('20-einfuegen');
    await button('Abbrechen').click();

    await frame.getByRole('button', { name: /^Dienstag .* bearbeiten$/ }).click();
    await shot('28-zeiten');
    await button('Abbrechen').click();

    const picture = bakingBlock(frame).locator('img').first();
    await picture.evaluate(image => image.scrollIntoView({ block: 'center' }));
    await picture.click();
    await page.getByRole('dialog', { name: 'Bild auswählen' }).waitFor();
    await shot('27-bild');
    await page.keyboard.press('Escape');

    await edit('Impressum');
    await shot('25-impressum');
}

async function areas() {
    await page.setViewportSize(ADMIN_SIZE);
    await open('pages');
    await button('Neue Seite').click();
    await shot('26-neue-seite');
    await open('media');
    await page.getByText('kaffee.jpg').first().click();
    await shot('10-medium');
    await open('events');
    await button('Neuer Termin').click();
    await page.getByLabel('Titel').fill('Kuchen-Abend');
    await page.getByLabel('Ort').fill(CAFE.Name);
    await shot('11-termin-dialog');
    await open('menu');
    await shot('12-menue');
    await open('forms');
    await page.getByText('Reservierung und Bestellung').first().click();
    await shot('13-baukasten');
    await open('design');
    await shot('14-design');
    await open('users');
    await shot('16-benutzer');
}

async function goOnline() {
    await open('pages');
    await button('Website online stellen').click();
    await button('Trotzdem online stellen').waitFor();
    await shot('29-nachfrage');
    await button('Trotzdem online stellen').click();
    await page.getByText('Ihre Website ist online').waitFor({ timeout: SLOW_STEP });
    await shot('30-online');
}

/** A text marked, then changed on a page that is already online. */
async function change() {
    await page.setViewportSize(EDITOR_SIZE);
    const frame = await edit('Willkommen');
    const text = bakingBlock(frame).locator('[contenteditable] p').first();
    await text.evaluate(paragraph => paragraph.scrollIntoView({ block: 'center' }));
    // three clicks mark the whole paragraph
    await text.click({ clickCount: 3 });
    await shot('22-text');
    await page.keyboard.press('ArrowRight');
    await page.keyboard.type(' Probieren Sie es aus.');
    await button('Änderungen veröffentlichen').waitFor();
    await shot('32-geaendert');
}

async function onThePhone() {
    await page.setViewportSize(PHONE_SIZE);
    await page.goto(`${BASE}/`);
    await shot('41-handy');
}

try {
    for (const step of [setUp, chooseTemplate, editor, areas, goOnline, change, onThePhone]) {
        console.log(step.name);
        await step();
    }
} finally {
    await browser.close();
}
