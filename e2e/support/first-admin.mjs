/*
 * The first admin of a fresh installation, with password + code: some tests need a website that has an admin of its own (hasAdminWhoCanSignIn).
 * Called by scripts/e2e-fresh.sh: E2E_URL=… E2E_SETUP_CODE=… node support/first-admin.mjs
 */
import { chromium } from '@playwright/test';
import { signUpWithPassword } from './signup.js';

const { E2E_URL: BASE, E2E_SETUP_CODE: CODE } = process.env;

const response = await fetch(`${BASE}/api/auth/setup`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ code: CODE, name: 'E2E Inhaber' }),
});
if (!response.ok) {
    throw new Error(`the first admin could not be created: ${response.status}`);
}
const { inviteToken } = await response.json();
const browser = await chromium.launch();
try {
    const page = await browser.newPage({ baseURL: BASE, locale: 'de-DE' });
    await signUpWithPassword(page, inviteToken, 'e2e-inhaber');
    // signed in: the page after it shows only then
    await page.waitForURL(url => !url.pathname.includes('/invite'));
} finally {
    await browser.close();
}
