/*
 * Without a passkey (e.g. Linux): invitation → password + code with an authenticator app → recovery codes → signed in → sign out → sign in
 * again with a recovery code → "Meine Anmeldung" shows password + code. The app is played by the test (TOTP from the key on the page).
 * Runs without the admin token, in every browser (no passkey involved).
 */
import { test, expect } from '@playwright/test';
import { createUser, deleteUser } from '../support/api.js';
import { violations } from '../support/axe.js';
import { totp } from '../support/totp.js';

test.use({ extraHTTPHeaders: {} });

/** Digits before the space in the code of an app. */
const HALF = 3;

test('invitedPersonSetsUpPasswordAndCodeAndSignsInAgain', async ({ page }) => {
    const suffix = Math.random().toString(36).slice(2, 7);
    const name = `E2E Passwort ${suffix}`;
    const loginName = `e2e-${suffix}`;
    const password = 'ein ganzer Satz als Passwort';
    const { user, inviteToken } = await createUser(name, 'EDITOR');
    try {
        await page.goto(`/admin/invite#${inviteToken}`);
        await expect(page.getByRole('heading', { name: `Willkommen, ${name}` })).toBeVisible();
        await page.getByRole('button', { name: 'Passwort und Code einrichten' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Passwort und Code einrichten' })).toBeVisible();
        await expect(page.getByRole('img', { name: 'QR-Code für die Authenticator-App' })).toBeVisible();
        expect(await violations(page)).toEqual([]);

        await page.getByLabel('Anmeldename').fill(loginName);
        await page.getByLabel('Passwort', { exact: true }).fill(password);
        await page.getByLabel('Passwort wiederholen').fill('ein anderer Satz als Passwort');
        const secret = await page.getByLabel('Schlüssel für die App').textContent();
        // typed with the space many apps show and copy: "123 456"
        const code = totp(secret);
        await page.getByLabel('Code aus der App').pressSequentially(`${code.slice(0, HALF)} ${code.slice(HALF)}`);
        await page.getByRole('button', { name: 'Einrichten' }).click();
        await expect(page.getByText('Die beiden Passwörter sind nicht gleich.')).toBeVisible();

        await page.getByLabel('Passwort wiederholen').fill(password);
        await page.getByRole('button', { name: 'Einrichten' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Ihre Notfall-Codes' })).toBeVisible();
        const codes = await page.getByRole('list', { name: 'Ihre Notfall-Codes' }).getByRole('listitem').allTextContents();
        expect(codes).toHaveLength(10);
        expect(await violations(page)).toEqual([]);
        await page.getByRole('button', { name: 'Weiter zur Verwaltung' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

        await page.getByRole('button', { name }).click();
        await page.getByRole('menuitem', { name: 'Abmelden' }).click();
        await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|Verwaltung einrichten)$/ })).toBeVisible();

        // the app code of the setup counts only once — a recovery code instead
        await page.getByRole('button', { name: 'Mit Passwort und Code anmelden' }).click();
        expect(await violations(page)).toEqual([]);
        await page.getByLabel('Anmeldename').fill(loginName.toUpperCase());
        await page.getByLabel('Passwort', { exact: true }).fill(password);
        await page.getByLabel('Code aus der App').fill(codes[0]);
        await page.getByRole('button', { name: 'Anmelden', exact: true }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

        await page.goto('/admin/account');
        await expect(page.getByRole('heading', { name: 'Passwort und Code' })).toBeVisible();
        await expect(page.getByText(`„${loginName}“`)).toBeVisible();
        await expect(page.getByText('Notfall-Codes übrig: 9.')).toBeVisible();
        expect(await violations(page)).toEqual([]);
        // the only way in: it cannot be removed
        await expect(page.getByRole('button', { name: 'Passwort und Code entfernen' })).toHaveCount(0);
        await expect(page.getByText('Passwort und Code sind Ihr einziger Weg in die Verwaltung.')).toBeVisible();

        // ticket #4: a new password and a new phone right here, confirmed with the code of the old app
        await page.getByRole('button', { name: 'Passwort und Code ändern' }).click();
        const newPassword = 'ein neuer ganzer Satz als Passwort';
        await page.getByLabel('Anmeldename').fill(loginName);
        await page.getByLabel('Passwort', { exact: true }).fill(newPassword);
        await page.getByLabel('Passwort wiederholen').fill(newPassword);
        const newSecret = await page.getByLabel('Schlüssel für die App').textContent();
        expect(newSecret).not.toEqual(secret);
        expect(await violations(page)).toEqual([]);
        await page.getByLabel('Code aus der App').fill(totp(newSecret));
        await page.getByRole('button', { name: 'Einrichten' }).click();
        const confirm = page.getByRole('dialog');
        // the app's code of this half minute was used to set up — each counts once, so a recovery code here
        await confirm.getByLabel('Code aus der App').fill(codes[1]);
        await confirm.getByRole('button', { name: 'Mit Code bestätigen' }).click();
        await expect(page.getByText('Passwort und Code sind eingerichtet.')).toBeVisible();
        const newCodes = await page.getByRole('list', { name: 'Ihre Notfall-Codes' }).getByRole('listitem').allTextContents();
        expect(newCodes).toHaveLength(10);
        await expect(page.getByText('Notfall-Codes übrig: 10.')).toBeVisible();

        // signed in again with the new password; the old one is void
        await page.getByRole('button', { name }).click();
        await page.getByRole('menuitem', { name: 'Abmelden' }).click();
        await page.getByRole('button', { name: 'Mit Passwort und Code anmelden' }).click();
        await page.getByLabel('Anmeldename').fill(loginName);
        await page.getByLabel('Passwort', { exact: true }).fill(password);
        // the app code of the setup counts only once — a recovery code of the new ones
        await page.getByLabel('Code aus der App').fill(newCodes[0]);
        await page.getByRole('button', { name: 'Anmelden', exact: true }).click();
        await expect(page.getByRole('alert')).toBeVisible();
        await page.getByLabel('Passwort', { exact: true }).fill(newPassword);
        await page.getByRole('button', { name: 'Anmelden', exact: true }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});
