/*
 * A person follows their invitation and sets up password + code (no passkey: runs in every browser) — then they are signed in.
 */
import { totp } from './totp.js';

const PASSWORD = 'ein ganzer Satz als Passwort';

export async function signUpWithPassword(page, inviteToken, loginName) {
    await page.goto(`/admin/invite#${inviteToken}`);
    await page.getByRole('button', { name: 'Passwort und Code einrichten' }).click();
    await page.getByLabel('Anmeldename').fill(loginName);
    await page.getByLabel('Passwort', { exact: true }).fill(PASSWORD);
    await page.getByLabel('Passwort wiederholen').fill(PASSWORD);
    const secret = await page.getByLabel('Schlüssel für die App').textContent();
    await page.getByLabel('Code aus der App').fill(totp(secret));
    await page.getByRole('button', { name: 'Einrichten' }).click();
    await page.getByRole('button', { name: 'Weiter zur Verwaltung' }).click();
}
