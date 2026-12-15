/*
 * The real passkey flow in the browser (Chrome's virtual authenticator): invitation → set up passkey → signed in →
 * sign out → sign in again; own devices (add after a passkey confirmation, remove a lost one). Runs without the admin
 * token.
 */
import { test, expect } from '@playwright/test';
import { createUser, deleteUser } from '../support/api.js';
import { violations } from '../support/axe.js';
import { openPerson } from '../support/people.js';
import { adminToken } from '../support/token.js';

test.skip(({ browserName }) => browserName !== 'chromium', 'virtual authenticator only in Chrome');
test.use({ extraHTTPHeaders: {} });

test('invitedPersonSetsUpPasskeySignsOutAndInAgain', async ({ page, context }) => {
    const name = `E2E Person ${Math.random().toString(36).slice(2, 7)}`;
    const { user, inviteToken } = await createUser(name, 'EDITOR');
    try {
        const cdp = await context.newCDPSession(page);
        await cdp.send('WebAuthn.enable');
        await cdp.send('WebAuthn.addVirtualAuthenticator', {
            options: { protocol: 'ctap2', transport: 'internal', hasResidentKey: true, hasUserVerification: true, isUserVerified: true },
        });

        await page.goto(`/admin/invite#${inviteToken}`);
        await expect(page.getByRole('heading', { name: `Willkommen, ${name}` })).toBeVisible();
        await page.getByRole('button', { name: 'Passkey einrichten' }).click();

        // signed in as editor: pages yes, admin areas not in the navigation
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
        const nav = page.getByRole('navigation', { name: 'Hauptnavigation' });
        await expect(nav.getByRole('link', { name: 'Medien' })).toBeVisible();
        await expect(nav.getByRole('link', { name: 'Einstellungen' })).toHaveCount(0);
        await page.goto('/admin/settings');
        await expect(page).toHaveURL(/\/admin\/pages$/);

        await page.getByRole('button', { name }).click();
        await page.getByRole('menuitem', { name: 'Abmelden' }).click();
        // sign-in page (or setup, while no admin has a passkey — sign-in is offered there too)
        await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|Verwaltung einrichten)$/ })).toBeVisible();

        await page.getByRole('button', { name: 'Mit Passkey anmelden' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

        // the invitation is used up
        await page.goto(`/admin/invite#${inviteToken}`);
        await expect(page.getByRole('heading', { name: 'Einladung ungültig' })).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});

test('withoutSignInOnlyTheLoginIsShown', async ({ page, request }) => {
    await page.goto('/admin/pages');
    // sign-in, or on a fresh installation the setup of the first admin — never the admin itself
    await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|Verwaltung einrichten)$/ })).toBeVisible();
    await expect(page.getByRole('navigation', { name: 'Hauptnavigation' })).toHaveCount(0);
    const response = await request.get('/api/admin/pages', { headers: { Authorization: '' } });
    expect(response.status()).toBe(401);
});

/** A passkey "device" in Chrome: built in, with fingerprint (always confirmed). */
async function addAuthenticator(cdp) {
    const { authenticatorId } = await cdp.send('WebAuthn.addVirtualAuthenticator', {
        options: { protocol: 'ctap2', transport: 'internal', hasResidentKey: true, hasUserVerification: true, isUserVerified: true },
    });
    return authenticatorId;
}

test('ownDevicesAreAddedAfterConfirmationAndALostOneIsRemoved', async ({ page, context, browser }, testInfo) => {
    const name = `E2E Geräte ${Math.random().toString(36).slice(2, 7)}`;
    const { user, inviteToken } = await createUser(name, 'EDITOR');
    try {
        const cdp = await context.newCDPSession(page);
        await cdp.send('WebAuthn.enable');
        const laptop = await addAuthenticator(cdp);
        await page.goto(`/admin/invite#${inviteToken}`);
        // help for computers without a fingerprint reader, folded away
        await page.getByText('Kein Fingerabdruck am Rechner? So geht es trotzdem').click();
        await expect(page.getByText(/^Windows-PIN:/)).toBeVisible();
        await page.getByRole('button', { name: 'Passkey einrichten' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

        await page.getByRole('button', { name }).click();
        await page.getByRole('menuitem', { name: 'Meine Anmeldung' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Meine Anmeldung' })).toBeVisible();
        const devices = page.getByRole('table', { name: 'Meine Geräte' }).getByRole('row');
        await expect(devices).toHaveCount(2);
        await expect(page.getByText(/^Tipp: Richten Sie ein zweites Gerät ein/)).toBeVisible();
        // the only device cannot be removed
        await expect(page.getByRole('button', { name: /entfernen$/ })).toHaveCount(0);
        expect(await violations(page, { minPasses: 10 })).toEqual([]);

        // adding needs the passkey once more — in a dialog first (browsers want a click right before)
        await page.getByRole('button', { name: 'Gerät hinzufügen' }).click();
        const dialog = page.getByRole('dialog', { name: 'Kurz bestätigen' });
        await expect(dialog).toBeVisible();
        expect(await violations(page, { minPasses: 10 })).toEqual([]);
        await dialog.getByRole('button', { name: 'Mit Passkey bestätigen' }).click();
        await expect(dialog).toHaveCount(0);
        // the browser then sets up the new passkey (here on the same virtual device)
        await expect(page.getByText('Das Gerät ist eingerichtet. Sie können sich ab jetzt auch damit anmelden.')).toBeVisible();
        await expect(devices).toHaveCount(3);

        // the first passkey is lost: gone from the device, and removed here — still confirmed, only "are you sure"
        const { credentials } = await cdp.send('WebAuthn.getCredentials', { authenticatorId: laptop });
        const used = credentials.reduce((first, credential) => credential.signCount > first.signCount ? credential : first);
        await cdp.send('WebAuthn.removeCredential', { authenticatorId: laptop, credentialId: used.credentialId });
        await page.getByRole('button', { name: /^Passkey, eingerichtet am .* entfernen$/ }).first().click();
        await page.getByRole('alertdialog', { name: 'Gerät entfernen?' }).getByRole('button', { name: 'Entfernen' }).click();
        await expect(page.getByText(/^Das Gerät ist entfernt\./)).toBeVisible();
        await expect(devices).toHaveCount(2);
        // still signed in here (the other sessions ended)
        await page.reload();
        await expect(page.getByRole('heading', { level: 1, name: 'Meine Anmeldung' })).toBeVisible();

        // sign out everywhere else
        await page.getByRole('button', { name: 'Auf allen anderen Geräten abmelden' }).click();
        const ask = page.getByRole('alertdialog', { name: 'Auf allen anderen Geräten abmelden?' });
        await ask.getByRole('button', { name: 'Auf allen anderen Geräten abmelden' }).click();
        await expect(page.getByText('Erledigt. Auf allen anderen Geräten sind Sie jetzt abgemeldet.')).toBeVisible();
        await page.reload();
        await expect(page.getByRole('heading', { level: 1, name: 'Meine Anmeldung' })).toBeVisible();

        // an admin sees the remaining device of this person
        const admin = await browser.newContext({
            baseURL: testInfo.project.use.baseURL,
            extraHTTPHeaders: { Authorization: `Bearer ${adminToken()}` },
        });
        try {
            const adminPage = await admin.newPage();
            await adminPage.goto('/admin/users');
            await openPerson(adminPage, name);
            await adminPage.getByRole('button', { name: `1 Gerät(e) von ${name} ansehen` }).click();
            const list = adminPage.getByRole('dialog', { name: `Geräte von ${name}` });
            await expect(list.getByRole('row')).toHaveCount(2);
            expect(await violations(adminPage, { minPasses: 10 })).toEqual([]);
            await list.getByRole('button', { name: 'Schließen' }).click();
            await expect(list).toHaveCount(0);
        } finally {
            await admin.close();
        }

        // signing in goes on with the remaining passkey
        await page.getByRole('button', { name }).click();
        await page.getByRole('menuitem', { name: 'Abmelden' }).click();
        await page.getByRole('button', { name: 'Mit Passkey anmelden' }).click();
        await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();
    } finally {
        await deleteUser(user.id);
    }
});
