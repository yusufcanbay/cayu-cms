/*
 * The user guide as a PDF: handbook.html with the pictures of shots.mjs, the address, the person to ask and the version filled in.
 * Tagged (readable for screen readers), with bookmarks and a contents list to click. Called by scripts/handbook.sh.
 */
import { copyFileSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';

const HERE = dirname(fileURLToPath(import.meta.url));
const { HANDBOOK_OUT: OUT, HANDBOOK_PDF: PDF, HANDBOOK_VERSION: VERSION, HANDBOOK_ADDRESS: ADDRESS, HANDBOOK_CONTACT: CONTACT } = process.env;

const VALUES = {
    address: ADDRESS,
    contact: CONTACT,
    version: VERSION,
    date: new Date().toLocaleDateString('de-DE', { day: 'numeric', month: 'long', year: 'numeric' }),
};
const FOOTER = `<div style="font: 8pt Arial; width: 100%; text-align: center; color: #555">
    CaYu CMS Benutzerbuch, Seite <span class="pageNumber"></span> von <span class="totalPages"></span></div>`;

const escaped = (text) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;');

// a placeholder is a name in double braces: ✓ {{address}} ✗ [[…]] (the open spots of a template, shown in the text)
const html = readFileSync(join(HERE, 'handbook.html'), 'utf8').replace(/\{\{(\w+)\}\}/g, (whole, name) => {
    if (!VALUES[name]) {
        throw new Error(`no value for ${whole}`);
    }
    return escaped(VALUES[name]);
});
writeFileSync(join(OUT, 'handbook.html'), html);
copyFileSync(join(HERE, 'handbook.css'), join(OUT, 'handbook.css'));

const browser = await chromium.launch();
try {
    const page = await browser.newPage();
    await page.goto(`file://${join(OUT, 'handbook.html')}`);
    const missing = await page.evaluate(() => {
        // the contents list leads to its chapters, "3. Eine Vorlage wählen" is the third entry
        const chapters = [...document.querySelectorAll('h1')].filter(heading => /^\d+\. /.test(heading.textContent));
        const entries = [...document.querySelector('ol').children];
        if (chapters.length !== entries.length) {
            throw new Error(`${entries.length} entries in the contents, ${chapters.length} chapters`);
        }
        chapters.forEach((heading, index) => {
            heading.id = `chapter-${index + 1}`;
            const link = document.createElement('a');
            link.href = `#${heading.id}`;
            link.textContent = entries[index].textContent;
            entries[index].replaceChildren(link);
        });
        return [...document.images].filter(image => !image.naturalWidth).map(image => image.getAttribute('src'));
    });
    if (missing.length) {
        throw new Error(`pictures missing: ${missing.join(', ')}`);
    }
    await page.pdf({ path: PDF, preferCSSPageSize: true, tagged: true, outline: true, displayHeaderFooter: true, headerTemplate: '<span></span>', footerTemplate: FOOTER });
} finally {
    await browser.close();
}
