/*
 * The pictures of the user guide: walks through a new, empty installation as its first person does — setup code, passkey, template, editor,
 * going online — and photographs each step. Only for an installation made for this (scripts/handbook.sh): it fills the website.
 * A step that no longer works ends the script: then the guide would describe something the admin does not have any more.
 */
import { chromium } from '@playwright/test';
import { beginning, LANGUAGE, text } from './adminTexts.mjs';

const { HANDBOOK_URL: BASE, HANDBOOK_CODE: CODE, HANDBOOK_OUT: OUT } = process.env;

/** An invented café; example domains never belong to anyone (RFC 2606). */
const CAFE = { name: 'Café Morgenrot', street: 'Musterstraße 12', postalCode: '10115', city: 'Berlin', phone: '030 1234567', email: 'hallo@cafe-morgenrot.example' };
/** Shown in the picture instead of the real code: same form (16 letters and digits). */
const EXAMPLE_CODE = 'ABCD2345EFGH6789';

const SIGN_IN_SIZE = { width: 1100, height: 760 };
const ADMIN_SIZE = { width: 1280, height: 860 };
const EDITOR_SIZE = { width: 1440, height: 800 };
/** The café template is in German, also in the English guide: its pages, its form, a picture and a day of the opening hours. */
const HOME = 'Willkommen';
const LEGAL_NOTICE = 'Impressum';
const FORM = 'Reservierung und Bestellung';
const PICTURE = 'kaffee.jpg';
const DAY = 'Dienstag';
/** From the same template: the block with a text and a picture (data-cayu-block holds a generated id, so it is found by its text). */
const BAKING_TEXT = 'Unsere Kuchen backen';
const PHONE_SIZE = { width: 390, height: 780 };
/** About 1700 pixels for the usual width: sharp on paper, the PDF still small enough for a mail. */
const SHARPNESS = 1.35;
const JPEG_QUALITY = 82;
/** Where the admin keeps its language in the browser (services/admin-gui/src/App.js). */
const ADMIN_LANGUAGE_KEY = 'cayu-admin-lang';
/** For dates written by the admin; the browser's own date and time fields stay American here, no setting of Playwright changes them. */
const LOCALE = { de: 'de-DE', en: 'en-GB' }[LANGUAGE];
/** Milliseconds until dialogs, panels and pictures have come to rest. */
const SETTLE = 1200;
/** Creating a website from a template and publishing take longer than a click. */
const SLOW_STEP = 40_000;
/** Anything else that takes longer is a step that no longer fits the admin. */
const STEP = 10_000;

const browser = await chromium.launch();
const context = await browser.newContext({ locale: LOCALE, viewport: SIGN_IN_SIZE, deviceScaleFactor: SHARPNESS });
context.setDefaultTimeout(STEP);
await context.addInitScript(([key, language]) => localStorage.setItem(key, language), [ADMIN_LANGUAGE_KEY, LANGUAGE]);
const page = await context.newPage();

async function shot(name) {
    await page.waitForTimeout(SETTLE);
    await page.screenshot({ path: `${OUT}/${name}.jpg`, type: 'jpeg', quality: JPEG_QUALITY });
    console.log(`  ${name}`);
}

/** A button of the admin by the key of its text. */
const button = (key) => page.getByRole('button', { name: text(key), exact: true });
const dialog = (key) => page.getByRole('dialog', { name: text(key) });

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
    await page.getByLabel(text('auth.setupCode')).fill(EXAMPLE_CODE);
    await page.getByLabel(text('auth.yourName')).fill('Maria Muster');
    await shot('01-code');
    await page.getByLabel(text('auth.setupCode')).fill(CODE);
    await button('auth.setupNext').click();
    await button('auth.createPasskey').waitFor();
    await shot('02-passkey');
    await button('auth.createPasskey').click();
    await page.getByText(text('siteTemplates.title')).waitFor();
}

async function chooseTemplate() {
    await page.setViewportSize(ADMIN_SIZE);
    await shot('03-vorlagen');
    await page.getByRole('button', { name: text('siteTemplates.chooseNamed', { name: text('siteTemplates.items.cafe.name') }) }).click();
    for (const [field, value] of Object.entries(CAFE)) {
        await page.getByLabel(text(`siteTemplates.fields.${field}`)).first().fill(value);
    }
    await shot('04-angaben');
    await button('siteTemplates.build').click();
    await page.getByText(beginning('siteTemplates.done')).waitFor({ timeout: SLOW_STEP });
    await shot('05-seiten');
}

async function editor() {
    await page.setViewportSize(EDITOR_SIZE);
    const frame = await edit(HOME);
    await shot('06-editor');
    await button('editor.addComponent').click();
    await dialog('editor.addComponent').waitFor();
    await shot('20-einfuegen');
    await button('common.cancel').click();

    await frame.getByRole('button', { name: DAY }).first().click();
    await shot('28-zeiten');
    await button('common.cancel').click();

    const picture = bakingBlock(frame).locator('img').first();
    await picture.evaluate(image => image.scrollIntoView({ block: 'center' }));
    await picture.click();
    await dialog('editor.chooseMedia.image').waitFor();
    await shot('27-bild');
    await page.keyboard.press('Escape');

    await edit(LEGAL_NOTICE);
    await shot('25-impressum');
}

async function areas() {
    await page.setViewportSize(ADMIN_SIZE);
    await open('pages');
    await button('pages.new.button').click();
    await shot('26-neue-seite');
    await open('media');
    await page.getByText(PICTURE).first().click();
    await shot('10-medium');
    await open('events');
    await button('events.new').click();
    await page.getByLabel(text('events.title')).fill('Kuchen-Abend');
    await page.getByLabel(text('events.place')).fill(CAFE.name);
    await shot('11-termin-dialog');
    await open('menu');
    await shot('12-menue');
    await open('forms');
    await page.getByText(FORM).first().click();
    await shot('13-baukasten');
    await open('design');
    await shot('14-design');
    await open('users');
    await shot('16-benutzer');
}

async function goOnline() {
    await open('pages');
    await button('siteLaunch.launch').click();
    await button('siteLaunch.openConfirm').waitFor();
    await shot('29-nachfrage');
    await button('siteLaunch.openConfirm').click();
    await page.getByText(beginning('siteLaunch.launched')).waitFor({ timeout: SLOW_STEP });
    await shot('30-online');
}

/** A text marked, then changed on a page that is already online. */
async function change() {
    await page.setViewportSize(EDITOR_SIZE);
    const frame = await edit(HOME);
    const paragraph = bakingBlock(frame).locator('[contenteditable] p').first();
    await paragraph.evaluate(element => element.scrollIntoView({ block: 'center' }));
    // three clicks mark the whole paragraph
    await paragraph.click({ clickCount: 3 });
    await shot('22-text');
    await page.keyboard.press('ArrowRight');
    await page.keyboard.type(' Probieren Sie es aus.');
    await button('editor.publishState.changed.label').waitFor();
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
