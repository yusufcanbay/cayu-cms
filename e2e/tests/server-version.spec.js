/*
 * The version of CaYu under Settings: what runs, what is new, "Jetzt aktualisieren" for new features, a failed update. The local Docker runs in
 * channel main, where the server writes nothing (the card stays away) — so the answers of the server are set here (page.route); what the server
 * does with a request is tried in scripts/install-test.sh.
 */
import { test, expect } from '@playwright/test';
import { violations } from '../support/axe.js';

const UPDATE = '**/api/admin/update';
const CHANGES_DE = '## 0.2.0 — 22.12.2026\n\n- Neu: Kalender als Monat\n- Fehlerkorrekturen kommen nachts\n';
const OFFER = { known: true, running: 'v0.1.1', available: 'v0.2.0', newFeatures: true, changesDe: CHANGES_DE, changesEn: '', failed: null, requested: null,
    checkedAt: '2026-12-22T03:15:00Z' };
/** Longer than a night and its reserve (CHECK_VALID_HOURS in versionCheck.js). */
const TWO_DAYS_MS = 2 * 24 * 60 * 60 * 1000;

function answer(route, body) {
    return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) });
}

test('aVersionWithNewFeaturesIsShownWithWhatIsNewAndStartedByAPerson', async ({ page }) => {
    let asked = null;
    await page.route(UPDATE, (route) => {
        if (route.request().method() === 'POST') {
            asked = route.request().postDataJSON();
            return answer(route, { ...OFFER, requested: 'v0.2.0' });
        }
        return answer(route, OFFER);
    });
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Version' });
    await expect(section.getByText('Hier läuft CaYu v0.1.1.')).toBeVisible();
    await expect(section.getByText('Version v0.2.0 mit neuen Funktionen ist da.')).toBeVisible();
    // what is new: closed at first, opened with its button
    await section.getByRole('button', { name: 'Was neu ist' }).click();
    await expect(section.getByRole('heading', { name: '0.2.0 — 22.12.2026' })).toBeVisible();
    await expect(section.getByRole('listitem').filter({ hasText: 'Neu: Kalender als Monat' })).toBeVisible();
    expect(await violations(page)).toEqual([]);

    await section.getByRole('button', { name: 'Jetzt aktualisieren' }).click();
    await expect(section.getByText('Update auf v0.2.0 ist angefragt und beginnt in wenigen Minuten.', { exact: false })).toBeVisible();
    expect(asked).toEqual({ version: 'v0.2.0' });
    await expect(section.getByRole('button', { name: 'Jetzt aktualisieren' })).toHaveCount(0);
});

test('aFixComesTonightAndAFailedUpdateIsSaid', async ({ page }) => {
    await page.route(UPDATE, route => answer(route, { ...OFFER, available: 'v0.1.3', newFeatures: false, failed: 'v0.1.2' }));
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Version' });
    await expect(section.getByRole('alert')).toContainText('Das Update auf v0.1.2 hat nicht geklappt.');
    await expect(section.getByText('Fehlerkorrektur v0.1.3 ist da und wird heute Nacht automatisch eingespielt.')).toBeVisible();
    await expect(section.getByRole('button', { name: 'Jetzt aktualisieren' })).toHaveCount(0);
    expect(await violations(page)).toEqual([]);
});

test('theNewestVersionIsOnlySaidWhenTheServerLookedLately', async ({ page }) => {
    let checkedAt = new Date().toISOString();
    await page.route(UPDATE, route => answer(route, { ...OFFER, available: null, newFeatures: false, changesDe: null, checkedAt }));
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Version' });
    await expect(section.getByText('Das ist die neueste Version.')).toBeVisible();
    await expect(section.getByText('Zuletzt nachgesehen:', { exact: false })).toBeVisible();

    checkedAt = new Date(Date.now() - TWO_DAYS_MS).toISOString();
    await page.reload();
    await expect(section.getByText('Ob es seitdem eine neuere gibt, ist nicht bekannt.', { exact: false })).toBeVisible();
    await expect(section.getByText('Das ist die neueste Version.')).toHaveCount(0);
    expect(await violations(page)).toEqual([]);
});

test('anOfferThatChangedMeanwhileIsLoadedAnew', async ({ page }) => {
    await page.route(UPDATE, (route) => {
        if (route.request().method() === 'POST') {
            return route.fulfill({ status: 409, contentType: 'application/json', body: JSON.stringify({ code: 'update.notOffered' }) });
        }
        return answer(route, OFFER);
    });
    await page.goto('/admin/settings');
    const section = page.getByRole('region', { name: 'Version' });
    await section.getByRole('button', { name: 'Jetzt aktualisieren' }).click();
    await expect(section.getByText('Diese Version wird gerade nicht angeboten', { exact: false })).toBeVisible();
});

test('whereTheServerWritesNothingTheCardStaysAway', async ({ page }) => {
    // the local Docker itself: channel main
    await page.goto('/admin/settings');
    await expect(page.getByRole('region', { name: 'Zustand des Servers' })).toBeVisible();
    await expect(page.getByRole('region', { name: 'Version' })).toHaveCount(0);
});
