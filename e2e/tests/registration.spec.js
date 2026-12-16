/*
 * Registration for dates (ticket #31) as a visitor does it: the page of the date (checked with axe), sign up, confirm by the link of the mail, the
 * date is full, sign off by the link of the second mail, the place is free again. The form names the time to keep and links the privacy page.
 * Needs the mail mock (the links are read from the log of core, support/mail.js).
 */
import { test, expect } from '@playwright/test';
import { createEvent, createPageWith, deleteEvent, deletePage, loadRegistrationSettings, publishPage, saveRegistrationSettings, uniqueSlug }
    from '../support/api.js';
import { violations } from '../support/axe.js';
import { linkInMail } from '../support/mail.js';

/** Days ahead of the date — never past while the test runs. */
const DAYS_AHEAD = 30;
const MS_PER_DAY = 24 * 60 * 60 * 1000;
/** One place: one registration fills the date. */
const ONE = 1;
/** Kept two weeks instead of the default month: the form must name this number. */
const KEEP_DAYS = 14;
const CONFIRM = '/api/registration/confirm/';
const CANCEL = '/api/registration/cancel/';

test.skip(({ browserName }) => browserName !== 'chromium', 'the settings of the registration are shared by the whole website — one browser is enough');

let event;
let privacy;
let settingsBefore;

test.beforeEach(async ({ browserName }) => {
    settingsBefore = await loadRegistrationSettings();
    const slug = uniqueSlug(`e2e-datenschutz-${browserName}`);
    privacy = await createPageWith(slug, { de: { slug, title: 'Datenschutz' } }, []);
    privacy.slug = slug;
    await publishPage(privacy.id);
    await saveRegistrationSettings({ ...settingsBefore, keepDays: KEEP_DAYS, privacyPage: privacy.id });
    const day = new Date(Date.now() + DAYS_AHEAD * MS_PER_DAY).toISOString().slice(0, 10);
    event = await createEvent({ startDate: day, titles: { de: `E2E Elternabend ${browserName}` }, categories: [], status: 'PUBLISHED',
        registration: { places: ONE, personsMax: ONE, daysSelectable: false } });
});

test.afterEach(async () => {
    await deleteEvent(event.id);
    await saveRegistrationSettings(settingsBefore);
    await deletePage(privacy.id);
});

test('signUpConfirmFullSignOffFreeAgain', async ({ page, browserName }) => {
    const email = `e2e-${browserName}-${Date.now()}@example.org`;
    const registration = `/registration/${event.id}/`;
    await page.goto(registration);
    const form = page.locator('form.cayu-form');
    await expect(form.getByText(`${KEEP_DAYS} Tage nach dem Termin`)).toBeVisible();
    await expect(form.getByRole('link', { name: 'Datenschutzerklärung' })).toHaveAttribute('href', `/${privacy.slug}/`);
    expect(await violations(page)).toEqual([]);

    await form.getByLabel('Name').fill('Erika Muster');
    await form.getByLabel('E-Mail-Adresse').fill(email);
    await form.getByLabel(/Ich bin einverstanden/).check();
    await form.getByRole('button', { name: 'Anmelden' }).click();
    await expect(page).toHaveURL(/\/registration\/sent\/$/);
    await expect(page.getByRole('heading', { level: 1, name: 'Fast geschafft' })).toBeVisible();

    // the link of the first mail shows a button; only the button confirms
    await page.goto(await linkInMail(email, CONFIRM));
    await page.getByRole('button', { name: 'Ja, ich komme' }).click();
    await expect(page).toHaveURL(/\/registration\/confirmed\/$/);
    expect(await violations(page)).toEqual([]);

    // the only place is taken: no form any more
    await page.goto(registration);
    await expect(page.getByText('Alle Plätze sind vergeben')).toBeVisible();
    await expect(page.locator('input[name="consent"]')).toHaveCount(0);

    // signed off by the link of the second mail: the place is free again
    await page.goto(await linkInMail(email, CANCEL));
    await page.getByRole('button', { name: 'Ja, abmelden' }).click();
    await expect(page).toHaveURL(/\/registration\/cancelled\/$/);
    await page.goto(registration);
    await expect(page.locator('input[name="consent"]')).toHaveCount(ONE);
});

test('fullWithAWaitingListTheNextMovesUp', async ({ page, browserName }) => {
    const day = new Date(Date.now() + DAYS_AHEAD * MS_PER_DAY).toISOString().slice(0, 10);
    const course = await createEvent({ startDate: day, titles: { de: `E2E Kurs mit Warteliste ${browserName}` }, categories: [], status: 'PUBLISHED',
        registration: { places: ONE, personsMax: ONE, daysSelectable: false, waitlist: true } });
    try {
        const registration = `/registration/${course.id}/`;
        const first = `e2e-erste-${browserName}-${Date.now()}@example.org`;
        const second = `e2e-zweite-${browserName}-${Date.now()}@example.org`;
        await signUp(page, registration, first);
        await page.goto(await linkInMail(first, CONFIRM));
        await page.getByRole('button', { name: 'Ja, ich komme' }).click();
        await expect(page).toHaveURL(/\/registration\/confirmed\/$/);

        // full: the form stays and says the waiting list
        await page.goto(registration);
        await expect(page.getByText('Sie können sich auf die Warteliste setzen lassen')).toBeVisible();
        expect(await violations(page)).toEqual([]);
        await signUp(page, registration, second);
        await page.goto(await linkInMail(second, CONFIRM));
        await page.getByRole('button', { name: 'Ja, ich komme' }).click();
        await expect(page).toHaveURL(/\/registration\/waiting\/$/);
        await expect(page.getByRole('heading', { level: 1, name: 'Sie stehen auf der Warteliste' })).toBeVisible();
        expect(await violations(page)).toEqual([]);
        const waitingCancel = await linkInMail(second, CANCEL);

        // the first signs off: the second moves up and gets a new link to sign off, which works
        await page.goto(await linkInMail(first, CANCEL));
        await page.getByRole('button', { name: 'Ja, abmelden' }).click();
        await expect(page).toHaveURL(/\/registration\/cancelled\/$/);
        await expect.poll(() => linkInMail(second, CANCEL)).not.toBe(waitingCancel);
        await page.goto(await linkInMail(second, CANCEL));
        await page.getByRole('button', { name: 'Ja, abmelden' }).click();
        await expect(page).toHaveURL(/\/registration\/cancelled\/$/);
    } finally {
        await deleteEvent(course.id);
    }
});

/** Fills and sends the form on the page of a date. */
async function signUp(page, registration, email) {
    await page.goto(registration);
    const form = page.locator('form.cayu-form');
    await form.getByLabel('Name').fill('Erika Muster');
    await form.getByLabel('E-Mail-Adresse').fill(email);
    await form.getByLabel(/Ich bin einverstanden/).check();
    await form.getByRole('button', { name: 'Anmelden' }).click();
    await expect(page).toHaveURL(/\/registration\/sent\/$/);
}
