/*
 * The design and the website settings in use when the tests start are put aside and known ones set — tests choose
 * colours, switch languages on and off and expect what they chose; they must not depend on how the website happens to
 * be set up. At the end both are put back. Global setup and teardown run once per test run, however many workers
 * Playwright starts; a file outside the repository keeps them, so a run that was cut off still gives them back next time.
 */
import { existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { loadDesign, loadSite, saveDesign, saveSite } from './api.js';

const KEPT = join(tmpdir(), 'cayu-e2e-design.json');

/** Every design setting at the server's default (DesignDto.DEFAULT) — a new setting belongs in here too. */
export const START_DESIGN = { color: 'blue', scheme: 'calm', accentColor: null, background: 'tinted', theme: 'klar',
    font: 'roboto', corners: 'rounded', nav: 'top', logoId: null, showName: true, portraits: 'theme', stickyHeader: false,
    footer: 'simple' };

/** The languages of the demo (scripts/demo.py): German with easy language, and English. */
export const START_SITE = { name: 'Hausarztpraxis Dr. Muster', defaultLanguage: 'de', languages: ['de', 'en'],
    easyLanguages: ['de'] };

export async function setUp() {
    const design = await loadDesign();
    const site = await loadSite();
    // a file left by a run that was cut off holds the real settings — the current ones are then the start settings
    if (!existsSync(KEPT)) {
        writeFileSync(KEPT, JSON.stringify({ design, site }));
    }
    await saveSite({ ...site, ...START_SITE });
    await saveDesign({ ...design, ...START_DESIGN });
}

export async function tearDown() {
    if (!existsSync(KEPT)) {
        return;
    }
    const kept = JSON.parse(readFileSync(KEPT, 'utf8'));
    // a file of an older run holds the design alone
    const { design, site } = kept.design ? kept : { design: kept, site: null };
    if (site) {
        await saveSite(site);
    }
    await saveDesign(design);
    rmSync(KEPT);
}
