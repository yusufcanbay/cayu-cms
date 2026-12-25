/*
 * Four-eyes principle (ticket #8): with the switch on a person of the editorial team hands a page in instead of publishing it; an admin
 * refuses it with a reason, the editorial team reads it at the page, hands it in again, and the admin publishes it. Two people signed in
 * with password + code, each in their own browser context — in one browser (the switch is shared).
 */
import { test, expect } from '@playwright/test';
import { createPage, createUser, deletePage, deleteUser, hasAdminWhoCanSignIn, loadPage, setReview, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';
import { signUpWithPassword } from '../support/signup.js';

test.use({ extraHTTPHeaders: {} });

// the switch is one for the whole website: two browsers at once would switch it off under each other's feet
test.skip(({ browserName }) => browserName !== 'chromium', 'the switch of the four-eyes principle is shared — one browser is enough');

test('editorHandsInAdminRefusesThenPublishes', async ({ browser }) => {
    // the admin signed up here could not be removed afterwards as the only one (users.lastAdmin) — a fresh website first needs its own admin
    test.skip(!(await hasAdminWhoCanSignIn()), 'the website has no admin of its own yet (scripts/docker.sh setup-code)');
    const suffix = Math.random().toString(36).slice(2, 7);
    const title = `E2E Freigabe ${suffix}`;
    const editorName = `E2E Redaktion ${suffix}`;
    const adminName = `E2E Prüfung ${suffix}`;
    const reason = 'Bitte das Datum der Veranstaltung ergänzen.';
    const page = await createPage(uniqueSlug('e2e-freigabe'), title);
    const editor = await createUser(editorName, 'EDITOR');
    const admin = await createUser(adminName, 'ADMIN');
    const editorContext = await browser.newContext({ locale: 'de-DE' });
    const adminContext = await browser.newContext({ locale: 'de-DE' });
    await setReview(true);
    try {
        const asEditor = await editorContext.newPage();
        const asAdmin = await adminContext.newPage();
        await signUpWithPassword(asEditor, editor.inviteToken, `e2e-red-${suffix}`);
        await signUpWithPassword(asAdmin, admin.inviteToken, `e2e-pruef-${suffix}`);

        // the list of pages offers the editorial team no publishing, but deleting a draft
        await asEditor.goto('/admin/pages');
        const row = asEditor.getByRole('row').filter({ hasText: title });
        await expect(row.getByRole('button', { name: `„${title}“ löschen` })).toBeVisible();
        await expect(row.getByRole('button', { name: `„${title}“ veröffentlichen` })).toHaveCount(0);

        // the editorial team hands in — there is no publishing for them
        await asEditor.goto(`/admin/pages/${page.id}`);
        await expect(asEditor.getByRole('button', { name: 'Zur Freigabe geben' })).toBeVisible();
        await expect(asEditor.getByRole('button', { name: 'Veröffentlichen', exact: true })).toHaveCount(0);
        await asEditor.getByRole('button', { name: 'Zur Freigabe geben' }).click();
        await expect(asEditor.getByText(`Wartet auf Freigabe (eingereicht von ${editorName}`)).toBeVisible();
        expect(await violations(asEditor)).toEqual([]);

        // the admin sees it waiting and refuses it with a reason
        await asAdmin.goto('/admin/pages');
        await expect(asAdmin.getByRole('row').filter({ hasText: title }).getByText('Wartet auf Freigabe')).toBeVisible();
        await asAdmin.goto(`/admin/pages/${page.id}`);
        await asAdmin.getByRole('button', { name: 'Ablehnen' }).click();
        const dialog = asAdmin.getByRole('dialog', { name: 'Nicht freigeben' });
        await dialog.getByLabel('Grund').fill(reason);
        expect(await violations(asAdmin)).toEqual([]);
        await dialog.getByRole('button', { name: 'Ablehnen' }).click();
        await expect(asAdmin.getByText('Die Seite ist nicht freigegeben, der Grund ist gesendet.')).toBeVisible();

        // the editorial team reads why, and hands it in again
        await asEditor.reload();
        await expect(asEditor.getByText(`Nicht freigegeben von ${adminName}: ${reason}`)).toBeVisible();
        await asEditor.getByRole('button', { name: 'Zur Freigabe geben' }).click();
        await expect(asEditor.getByText(`Nicht freigegeben von ${adminName}`)).toHaveCount(0);

        // the admin publishes it: online, nothing waits any more
        await asAdmin.reload();
        await asAdmin.getByRole('button', { name: 'Veröffentlichen', exact: true }).click();
        await expect.poll(async () => (await loadPage(page.id)).status).toBe('PUBLISHED');
        await asAdmin.reload();
        await expect(asAdmin.getByText('Wartet auf Freigabe')).toHaveCount(0);
    } finally {
        await setReview(false);
        await editorContext.close();
        await adminContext.close();
        await deleteUser(editor.user.id);
        await deleteUser(admin.user.id);
        await deletePage(page.id);
    }
});
