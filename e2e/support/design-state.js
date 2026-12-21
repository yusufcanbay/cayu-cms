/*
 * The design and the website settings in use when the tests start are put aside and known ones set — tests choose
 * colours, switch languages on and off and expect what they chose; they must not depend on how the website happens to
 * be set up — own CSS too (ticket #20): it is switched off while testing, as it may change every colour. The menus, the footer (draft and online), the social media links, the start page, the main address and the country are put aside
 * as they are (the test website, test-site.js, brings its own menus, footer, start page and main address). At the end all are put back — also what a test cut off by a timeout could not put back
 * itself (its finally never runs). Global setup and teardown run once per test run, however many workers
 * Playwright starts; a file outside the repository keeps them, so a run that was cut off still gives them back next time.
 */
import { existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { loadAddresses, loadCustomCss, loadDesign, loadHomePage, loadMenu, loadSite, loadSocial, loadStoredFooter, restoreFooter, saveAddress, saveCustomCss, saveDesign, saveHomePage, saveMenu,
    saveSite, saveSocial } from './api.js';
import { adminToken } from './token.js';

const url = (path) => (process.env.E2E_URL ?? 'http://localhost:8480') + path;
const headers = () => ({ Authorization: `Bearer ${adminToken()}` });

const KEPT = join(tmpdir(), 'cayu-e2e-design.json');

/** Every design setting at the server's default (DesignDto.DEFAULT) — a new setting belongs in here too. */
export const START_DESIGN = { color: 'blue', scheme: 'calm', accentColor: null, background: 'tinted', theme: 'klar',
    font: 'roboto', corners: 'rounded', nav: 'top', logoId: null, showName: true, portraits: 'theme', stickyHeader: false, contactBar: false,
    footer: 'simple', width: 'normal' };

/** The languages of the demo (site template "demo"): German with easy language, and English. */
export const START_SITE = { name: 'Hausarztpraxis Dr. Muster', defaultLanguage: 'de', languages: ['de', 'en'],
    easyLanguages: ['de'], searchEngines: true };

const COUNTRY = '/api/admin/settings/country';

export async function setUp() {
    const design = await loadDesign();
    const site = await loadSite();
    const menus = { MAIN: await loadMenu('MAIN'), FOOTER: await loadMenu('FOOTER') };
    const country = await (await fetch(url(COUNTRY), { headers: headers() })).json();
    const homePage = await loadHomePage();
    const footer = await loadStoredFooter();
    const social = await loadSocial();
    const customCss = await loadCustomCss();
    // null: the website has none — the test website then makes one and removes it again
    const mainAddress = (await loadAddresses()).find(address => address.main) ?? null;
    // a file left by a run that was cut off holds the real settings — the current ones are then the start settings
    if (!existsSync(KEPT)) {
        writeFileSync(KEPT, JSON.stringify({ design, site, menus, country, homePage, mainAddress, footer, social, customCss }));
    } else {
        // a file of a run cut off before own CSS existed: the CSS in use now is the real one
        const kept = JSON.parse(readFileSync(KEPT, 'utf8'));
        if (kept.design && !kept.customCss) {
            writeFileSync(KEPT, JSON.stringify({ ...kept, customCss }));
        }
    }
    // kept as it is, only switched off
    await saveCustomCss({ ...customCss, active: false });
    await saveSite({ ...site, ...START_SITE });
    await saveDesign({ ...design, ...START_DESIGN });
}

export async function tearDown() {
    if (!existsSync(KEPT)) {
        return;
    }
    const kept = JSON.parse(readFileSync(KEPT, 'utf8'));
    // a file of an older run holds the design alone
    const { design, site, menus, country, homePage, mainAddress, footer, social, customCss } = kept.design ? kept : { design: kept, site: null };
    // a file of a run before own CSS has none: the CSS then stays as the tests left it (off)
    if (customCss) {
        await saveCustomCss(customCss);
    }
    if (mainAddress) {
        await saveAddress(mainAddress.id, mainAddress);
    }
    if (homePage) {
        await saveHomePage(homePage);
    }
    if (site) {
        await saveSite(site);
    }
    for (const [menu, items] of Object.entries(menus ?? {})) {
        await saveMenu(menu, items);
    }
    if (social) {
        await saveSocial(social);
    }
    // a file of a run before the footer became blocks (ticket #45) has none
    if (footer) {
        await restoreFooter(footer);
    }
    if (country) {
        await fetch(url(COUNTRY), { method: 'PUT', headers: { ...headers(), 'Content-Type': 'application/json' }, body: JSON.stringify(country) });
    }
    await saveDesign(design);
    rmSync(KEPT);
}
