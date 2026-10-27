/*
 * The design in use when the tests start is put aside and a known one set — tests choose colours and expect what they
 * chose (an accent colour, for instance, changes how a colour is chosen). At the end it is put back. Global setup and
 * teardown run once per test run, however many workers Playwright starts; a file outside the repository keeps the
 * design, so a run that was cut off still gives it back next time.
 */
import { existsSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { loadDesign, saveDesign } from './api.js';

const KEPT = join(tmpdir(), 'cayu-e2e-design.json');

export const START_DESIGN = { color: 'blue', scheme: 'calm', accentColor: null, background: 'tinted', theme: 'klar',
    font: 'roboto', corners: 'rounded', nav: 'top' };

export async function setUp() {
    const current = await loadDesign();
    // a file left by a run that was cut off holds the real design — the current one is then the start design
    if (!existsSync(KEPT)) {
        writeFileSync(KEPT, JSON.stringify(current));
    }
    await saveDesign({ ...current, ...START_DESIGN });
}

export async function tearDown() {
    if (existsSync(KEPT)) {
        const kept = JSON.parse(readFileSync(KEPT, 'utf8'));
        await saveDesign(kept);
        rmSync(KEPT);
    }
}
