/*
 * Moving over from WordPress: the export file is imported in the admin, pages and posts become drafts, and the
 * report names what was left out. The images of this export live on an address that does not exist (.invalid) —
 * they are reported as not taken over.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { deletePage, uniqueSlug } from '../support/api.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];
const EXPORT = path.join(path.dirname(fileURLToPath(import.meta.url)), '../support/wordpress-export.xml');

test.use({ reducedMotion: 'reduce' });

test('wordPressExportBecomesDraftsWithAReport', async ({ page, request }) => {
    // own titles per run — the browsers run in parallel on the same site
    const tag = uniqueSlug('wp');
    const xml = fs.readFileSync(EXPORT, 'utf8').replaceAll('<title><![CDATA[', `<title><![CDATA[${tag} `);
    try {
        // with the other ways to bring something in, on the page of the website templates
        await page.goto('/admin/site-templates');
        await page.getByRole('button', { name: 'Aus WordPress importieren' }).click();
        const dialog = page.getByRole('dialog', { name: 'Aus WordPress importieren' });
        await dialog.getByLabel('Export-Datei (.xml)').setInputFiles({ name: 'export.xml', mimeType: 'text/xml', buffer: Buffer.from(xml) });
        expect((await new AxeBuilder({ page }).withTags(WCAG_AA).analyze()).violations.map(v => v.id)).toEqual([]);
        await dialog.getByRole('button', { name: 'Importieren' }).click();

        const report = page.getByRole('dialog', { name: 'Import abgeschlossen' });
        await expect(report).toContainText('Übernommen: 2 Seiten, 1 Beiträge und 0 Bilder — alle als Entwurf.');
        await expect(report).toContainText('1 Einträge aus dem Papierkorb');
        await expect(report.getByRole('listitem').filter({ hasText: `„${tag} Über uns“: Shortcode [contact-form-7] entfernt` })).toBeVisible();
        await expect(report.getByRole('listitem').filter({ hasText: 'Bild nicht übernommen' }).first()).toBeVisible();
        expect((await new AxeBuilder({ page }).withTags(WCAG_AA).analyze()).violations.map(v => v.id)).toEqual([]);
        await report.getByRole('button', { name: 'Schließen' }).click();

        await page.goto('/admin/pages');
        await expect(page.getByRole('row', { name: new RegExp(`${tag} Über uns`) })).toContainText('Entwurf');
    } finally {
        for (const p of await (await request.get('/api/admin/pages')).json()) {
            if (p.translations.de?.title?.startsWith(tag)) {
                await deletePage(p.id);
            }
        }
    }
});
