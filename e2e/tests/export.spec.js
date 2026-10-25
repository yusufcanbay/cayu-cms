/*
 * Export: all content as a ZIP from the settings page. The file is fetched over the API — Chromium sends the test's
 * sign-in header (admin token) with page requests, but not with downloads; real people are signed in by cookie.
 */
import { test, expect } from '@playwright/test';

test('allContentIsDownloadedAsZip', async ({ page, request }) => {
    await page.goto('/admin/settings');
    const link = page.getByRole('link', { name: 'Export herunterladen' });
    await expect(link).toHaveAttribute('href', '/api/admin/export');
    await expect(link).toHaveAttribute('download', '');

    const response = await request.get('/api/admin/export');
    expect(response.status()).toBe(200);
    expect(response.headers()['content-disposition']).toMatch(/^attachment; filename="cayu-export-\d{4}-\d{2}-\d{2}\.zip"$/);
    const zip = await response.body();
    // a ZIP (starts with "PK") with the content and the readme
    expect(zip.subarray(0, 2).toString()).toBe('PK');
    expect(zip.includes('content.json')).toBe(true);
    expect(zip.includes('LIESMICH.txt')).toBe(true);
});
