/*
 * Signing in over a login (OIDC, ticket #33) against a real Keycloak next to CaYu: scripts/docker.sh oidc-test on (realm cayu-e2e, login
 * "Test-Login"), off again afterwards. Invitation → connect with the login → signed in; "Meine Anmeldung" shows the connection; a protected action
 * is confirmed at the login; signing out and in again with the button; once the person is gone, the login opens nothing. Each browser has its own
 * user at Keycloak (a login belongs to one person in CaYu). Runs without the admin token: the browser goes to Keycloak too.
 */
import { test, expect } from '@playwright/test';
import { createUser, deleteUser } from '../support/api.js';
import { violations } from '../support/axe.js';

const BASE = process.env.E2E_URL ?? 'http://localhost:8480';
const KEYCLOAK = 'http://keycloak.localhost:8180';
const CONNECT = `${BASE}/api/auth/oidc/connect`;
const LOGIN = 'Test-Login';
/** The user at Keycloak of each browser (docker/oidc-test/realm.json): password = name + "-e2e". */
const KEYCLOAK_USER = { chrome: 'lena', firefox: 'max' };

/**
 * Clicks what leads to the login and signs in at Keycloak — unless it still knows the browser (then it sends it straight back). Asked to sign in
 * again (confirming), it shows the name fixed and only asks for the password.
 */
async function signInWith(page, start, user) {
    // the page the click ends at, after all redirects — the address alone does not tell: it can be the same before and after
    // (not CaYu's page in between, which only leads on to the login)
    const landed = page.waitForResponse(response => response.request().isNavigationRequest() && response.ok() && !response.url().startsWith(CONNECT));
    await start.click();
    const address = (await landed).url();
    if (address.startsWith(KEYCLOAK)) {
        await page.locator('#password').waitFor();
        if (await page.locator('#username').count() > 0) {
            await page.locator('#username').fill(user);
        }
        await page.locator('#password').fill(`${user}-e2e`);
        await page.locator('#kc-login').click();
    }
    return address;
}

test.describe('signing in over a login', () => {
    test.beforeEach(async ({ request }) => {
        const status = await (await request.get('/api/auth/status')).json();
        test.skip(status.oidc !== LOGIN, 'no test login: scripts/docker.sh oidc-test on');
    });

    test('invitedPersonConnectsConfirmsAndSignsInAgainWithTheLogin', async ({ browser }, testInfo) => {
        const user = KEYCLOAK_USER[testInfo.project.name];
        const context = await browser.newContext({ extraHTTPHeaders: {}, locale: 'de-DE' });
        const page = await context.newPage();
        const name = `E2E Login ${Math.random().toString(36).slice(2, 7)}`;
        const created = await createUser(name, 'EDITOR');
        let deleted = false;
        try {
            await page.goto(`/admin/invite#${created.inviteToken}`);
            await expect(page.getByRole('heading', { name: `Willkommen, ${name}` })).toBeVisible();
            await expect(page.getByRole('link', { name: `Mit ${LOGIN} verbinden` })).toBeVisible();
            expect(await violations(page)).toEqual([]);
            await signInWith(page, page.getByRole('link', { name: `Mit ${LOGIN} verbinden` }), user);
            await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

            await page.goto('/admin/account');
            await expect(page.getByRole('heading', { name: LOGIN })).toBeVisible();
            await expect(page.getByText(`Sie sind mit ${LOGIN} verbunden`)).toBeVisible();
            expect(await violations(page)).toEqual([]);

            // separating is protected: confirmed at the login (asked again there), back here — and refused, it is the only way in
            await page.getByRole('button', { name: 'Trennen' }).click();
            await page.getByRole('alertdialog').getByRole('button', { name: 'Trennen' }).click();
            const confirm = page.getByRole('dialog');
            await expect(confirm.getByRole('button', { name: `Mit ${LOGIN} bestätigen` })).toBeVisible();
            expect(await violations(page)).toEqual([]);
            const asked = await signInWith(page, confirm.getByRole('button', { name: `Mit ${LOGIN} bestätigen` }), user);
            expect(asked).toContain(KEYCLOAK);
            await expect(page).toHaveURL(/\/admin\/account$/);
            await expect(page.getByText('Bestätigt. Bitte wiederholen Sie jetzt, was Sie tun wollten.')).toBeVisible();
            await page.getByRole('button', { name: 'Trennen' }).click();
            await page.getByRole('alertdialog').getByRole('button', { name: 'Trennen' }).click();
            await expect(page.getByText('Trennen geht nicht: Sonst kämen Sie nicht mehr herein.')).toBeVisible();

            await page.getByRole('button', { name }).click();
            await page.getByRole('menuitem', { name: 'Abmelden' }).click();
            await expect(page.getByRole('link', { name: `Mit ${LOGIN} anmelden` })).toBeVisible();
            expect(await violations(page)).toEqual([]);
            await signInWith(page, page.getByRole('link', { name: `Mit ${LOGIN} anmelden` }), user);
            await expect(page.getByRole('heading', { level: 1, name: 'Seiten' })).toBeVisible();

            // leave the page first: still loading its lists, it would be refused in a moment (401) and go to the sign-in by itself — right into
            // the page.goto below
            await page.goto('about:blank');
            // the person is gone: the login alone opens nothing
            await deleteUser(created.user.id);
            deleted = true;
            await context.clearCookies({ domain: 'localhost', path: '/api' });
            await page.goto('/admin/');
            await signInWith(page, page.getByRole('link', { name: `Mit ${LOGIN} anmelden` }), user);
            await expect(page.getByText(`Die Anmeldung mit ${LOGIN} hat nicht geklappt.`)).toBeVisible();
            expect(await violations(page)).toEqual([]);
        } finally {
            if (!deleted) {
                await deleteUser(created.user.id);
            }
            await context.close();
        }
    });

    test('adminSeesTheLoginGivenByTheInstallation', async ({ page }) => {
        await page.goto('/admin/users');
        const card = page.getByRole('region', { name: 'Anmeldung mit einem Login' });
        await expect(card.getByText('Von der Installation vorgegeben.')).toBeVisible();
        await expect(card.getByLabel('Name auf dem Knopf')).toHaveValue(LOGIN);
        await expect(card.getByLabel('Adresse für den Anbieter')).toHaveValue(`${BASE}/api/auth/oidc/callback`);
        await expect(card.getByRole('button', { name: 'Speichern' })).toHaveCount(0);
        expect(await violations(page)).toEqual([]);
    });
});
