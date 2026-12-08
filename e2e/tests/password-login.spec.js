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
        await page.getByLabel('Code aus der App').fill(totp(secret));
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
    } finally {
        await deleteUser(user.id);
    }
});
