/*
 * The user guide as a PDF: handbook.de.html or handbook.en.html with the pictures of shots.mjs, the address, the person to ask and the version filled in.
 * Tagged (readable for screen readers), with bookmarks and a contents list to click. Called by scripts/handbook.sh.
 */
import { copyFileSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from '@playwright/test';
import { allTexts, LANGUAGE } from './adminTexts.mjs';

const HERE = dirname(fileURLToPath(import.meta.url));
const { HANDBOOK_OUT: OUT, HANDBOOK_PDF: PDF, HANDBOOK_VERSION: VERSION, HANDBOOK_ADDRESS: ADDRESS, HANDBOOK_CONTACT: CONTACT } = process.env;

/** What differs between the languages besides the text itself. */
const { LOCALE, FOOTER_TITLE, FOOTER_OF, PAGE, QUOTED } = {
    // names in quotes: ✓ „Neue Seite“ ✗ "Neue Seite"
    de: { LOCALE: 'de-DE', FOOTER_TITLE: 'CaYu CMS Benutzerbuch', PAGE: 'Seite', FOOTER_OF: 'von', QUOTED: /„([^“]+)“/g },
    // names in quotes: ✓ “New page” ✗ "New page"
    en: { LOCALE: 'en-GB', FOOTER_TITLE: 'CaYu CMS User Guide', PAGE: 'page', FOOTER_OF: 'of', QUOTED: /“([^”]+)”/g },
}[LANGUAGE];
/** Quoted names that are not texts of the admin: buttons of the browser, pages of the German templates. */
const OTHER_NAMES = ['anderes Gerät', 'other device', 'phone', 'Impressum', 'Datenschutz'];

const VALUES = {
    address: ADDRESS,
    contact: CONTACT,
    version: VERSION,
    date: new Date().toLocaleDateString(LOCALE, { day: 'numeric', month: 'long', year: 'numeric' }),
};
const FOOTER = `<div style="font: 8pt Arial; width: 100%; text-align: center; color: #555">
    ${FOOTER_TITLE}, ${PAGE} <span class="pageNumber"></span> ${FOOTER_OF} <span class="totalPages"></span></div>`;

const escaped = (text) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('"', '&quot;');

// a placeholder is a name in double braces: ✓ {{address}} ✗ [[…]] (the open spots of a template, shown in the text)
const source = readFileSync(join(HERE, `handbook.${LANGUAGE}.html`), 'utf8');
const html = source.replace(/\{\{(\w+)\}\}/g, (whole, name) => {
    if (!VALUES[name]) {
        throw new Error(`no value for ${whole}`);
    }
    return escaped(VALUES[name]);
});
// the guide names buttons as they are written in the admin; a renamed one has to be renamed here too ("Recipient" for "Recipient (email)" is fine)
const known = allTexts();
const unknown = [...source.matchAll(QUOTED)].map(([, name]) => name).filter(name => !OTHER_NAMES.includes(name) && !known.some(text => text.startsWith(name)));
if (unknown.length) {
    throw new Error(`the admin has no text for: ${unknown.join(', ')}`);
}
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
