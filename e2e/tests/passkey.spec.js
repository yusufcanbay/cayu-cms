/*
 * The real passkey flow in the browser (Chrome's virtual authenticator): invitation → set up passkey → signed in →
 * sign out → sign in again. Runs without the admin token.
 */
import { test, expect } from '@playwright/test';
import { createUser, deleteUser } from '../support/api.js';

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
        await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|CaYu CMS einrichten)$/ })).toBeVisible();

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
    await expect(page.getByRole('heading', { level: 1, name: /^(Anmelden|CaYu CMS einrichten)$/ })).toBeVisible();
    await expect(page.getByRole('navigation', { name: 'Hauptnavigation' })).toHaveCount(0);
    const response = await request.get('/api/admin/pages', { headers: { Authorization: '' } });
    expect(response.status()).toBe(401);
});
