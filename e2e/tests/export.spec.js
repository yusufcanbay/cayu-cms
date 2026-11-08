/*
 * Export: all content as a ZIP from the settings page. The file is fetched over the API — Chromium sends the test's
 * sign-in header (admin token) with page requests, but not with downloads; real people are signed in by cookie (and
 * confirm with their passkey first, see passkey.spec.js).
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

test('allContentIsDownloadedAsZip', async ({ page, request }) => {
    await page.goto('/admin/settings');
    await expect(page.getByRole('button', { name: 'Export herunterladen' })).toBeVisible();

    const response = await request.get('/api/admin/export');
    expect(response.status()).toBe(200);
    expect(response.headers()['content-disposition']).toMatch(/^attachment; filename="cayu-export-\d{4}-\d{2}-\d{2}\.zip"$/);
    const zip = await response.body();
    // a ZIP (starts with "PK") with the content and the readme
    expect(zip.subarray(0, 2).toString()).toBe('PK');
    expect(zip.includes('content.json')).toBe(true);
    expect(zip.includes('LIESMICH.txt')).toBe(true);
});

/*
 * The way back in: an export brought in from the settings page. Only the form here — bringing one in replaces the website of the running Docker
 * (and would leave its webhooks without their secret); ImportTest in core brings exports in and refuses broken ones.
 */
test('anExportCanBeBroughtInFromTheSettings', async ({ page }) => {
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Export einspielen' });
    await expect(section.getByLabel('Export-Datei (.zip)')).toBeVisible();
    await expect(section.getByRole('button', { name: 'Export einspielen' })).toBeDisabled();
    await expect(page.getByRole('checkbox', { name: 'Frühere Versionen der Seiten mitnehmen' })).not.toBeChecked();
    expect(await violations(page)).toEqual([]);
});
