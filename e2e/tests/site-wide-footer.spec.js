/*
 * The footer of every page (ticket #45), edited in the editor beside any page: blocks added, typed in, arranged in columns or full rows, moved and
 * deleted; a draft until an admin publishes it — the social media links too; the legal pages always linked. It belongs to the whole website, so
 * these tests run alone (project site-wide) and put the footer back exactly as it was (draft and online), and the social media links.
 */
import { test, expect } from '@playwright/test';
import { createPage, createUser, deletePage, deleteUser, hasAdminWhoCanSignIn, loadFooter, loadSocial, loadStoredFooter, restoreFooter, saveFooter,
    saveSocial, uniqueSlug } from '../support/api.js';
import { violations } from '../support/axe.js';
import { signUpWithPassword } from '../support/signup.js';
import { SITE } from '../support/test-site.js';

/** A profile address the platforms know: Instagram is told by it. */
const PROFILE = 'https://www.instagram.com/e2e-praxis';
/** The columns chosen in the footer's panel: three side by side on a wide screen. */
const THREE_COLUMNS = '3';

let stored;
let social;
let page;

test.beforeEach(async () => {
    stored = await loadStoredFooter();
    social = await loadSocial();
    page = await createPage(uniqueSlug('e2e-fusszeile'), 'E2E Fußzeile');
});

test.afterEach(async () => {
    await saveSocial(social);
    await restoreFooter(stored);
    await deletePage(page.id);
});

/** The editor of the test's page, the footer in its preview. */
async function openEditor(browserPage) {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('footer [data-cayu-footer]').first()).toBeVisible();
    return frame;
}

/** The HTML of the footer of a page of the website. */
async function footerOf(request, path) {
    const html = await (await request.get(path)).text();
    return html.slice(html.indexOf('<footer'));
}

/** The draft as the editor saved it, once it has the given number of blocks. */
async function draftWith(count) {
    await expect.poll(async () => (await loadFooter()).footer.blocks.length).toBe(count);
    return (await loadFooter()).footer;
}

test('footerBlocksAreAddedTypedArrangedMovedAndDeletedInTheEditor', async ({ page: browserPage }) => {
    const frame = await openEditor(browserPage);
    const blocks = frame.locator('footer [data-cayu-footer]');
    const count = await blocks.count();

    // added from the footer's own place: only components of the footer are offered
    await frame.getByRole('button', { name: 'Baustein in der Fußzeile' }).click();
    const dialog = browserPage.getByRole('dialog');
    await expect(dialog.getByRole('button', { name: /^Hero/ })).toHaveCount(0);
    expect(await violations(browserPage)).toEqual([]);
    await dialog.getByRole('button', { name: /^Kurzer Text/ }).click();
    await expect(blocks).toHaveCount(count + 1);

    // typed right in the preview
    const added = blocks.last();
    const text = added.locator('.cayu-footer__text');
    await text.click();
    await text.pressSequentially('E2E Fußzeilentext');
    await expect.poll(async () => JSON.stringify((await loadFooter()).footer.blocks)).toContain('E2E Fußzeilentext');

    // its width in the side panel: a full row of its own
    await added.hover();
    await added.getByRole('button', { name: /Einstellungen/ }).click();
    await browserPage.getByRole('combobox', { name: 'Breite' }).selectOption({ label: 'Ganze Zeile' });
    await expect(frame.locator('footer .cayu-footer__row').filter({ hasText: 'E2E Fußzeilentext' })).toHaveCount(1);
    expect(await violations(browserPage)).toEqual([]);

    // the columns of the whole footer in its own panel
    await frame.getByRole('button', { name: 'Fußzeile', exact: true }).click();
    await browserPage.getByRole('combobox', { name: 'Spalten nebeneinander' }).selectOption(THREE_COLUMNS);
    await expect(frame.locator(`footer .cayu-footer__columns--${THREE_COLUMNS}`)).toHaveCount(1);
    expect(await violations(browserPage)).toEqual([]);

    // a full row moves up and down, a column beside another left and right
    const row = frame.locator('footer [data-cayu-footer]').filter({ hasText: 'E2E Fußzeilentext' });
    await row.hover();
    await expect(row.getByRole('button', { name: /nach oben/ })).toBeVisible();
    await row.getByRole('button', { name: /nach oben/ }).click();
    await expect.poll(async () => (await loadFooter()).footer.blocks.findIndex(block => JSON.stringify(block).includes('E2E Fußzeilentext')))
        .toBe(count - 1);
    const column = frame.locator('footer [data-cayu-footer]').first();
    await column.hover();
    await expect(column.getByRole('button', { name: /nach rechts/ })).toBeVisible();

    // deleted again
    const again = frame.locator('footer [data-cayu-footer]').filter({ hasText: 'E2E Fußzeilentext' });
    await again.hover();
    await again.getByRole('button', { name: /löschen/ }).click();
    await browserPage.getByRole('alertdialog', { name: 'Komponente löschen?' }).getByRole('button', { name: 'Löschen' }).click();
    await draftWith(count);
    expect(JSON.stringify((await loadFooter()).footer.blocks)).not.toContain('E2E Fußzeilentext');
});

test('theFooterAndItsSocialMediaLinksGoOnlineOnlyWhenPublished', async ({ page: browserPage, request }) => {
    const { footer } = await loadFooter();
    const verband = { id: 'e2e-links', type: 'footer-links', data: { links: [{ label: { de: 'E2E Ärzteverband' }, link: 'https://example.org/verband' }] },
        options: {} };
    await saveFooter({ ...footer, blocks: [...footer.blocks, verband], social: [] });
    const frame = await openEditor(browserPage);

    // a profile typed into the side panel of a social media block: a draft like the rest of the footer
    await frame.getByRole('button', { name: 'Baustein in der Fußzeile' }).click();
    await browserPage.getByRole('dialog').getByRole('button', { name: /^Social Media/ }).click();
    const block = frame.locator('footer [data-cayu-type="footer-social"]');
    await block.hover();
    await block.getByRole('button', { name: /Einstellungen/ }).click();
    await browserPage.getByRole('button', { name: 'Profil hinzufügen' }).click();
    await browserPage.getByLabel('Adresse des Profils 1').fill(PROFILE);
    await expect(browserPage.getByLabel('Plattform 1')).toHaveValue('instagram');
    await expect.poll(async () => JSON.stringify((await loadFooter()).footer.social)).toContain(PROFILE);
    expect(await violations(browserPage)).toEqual([]);

    // the website keeps its footer until then
    const before = await footerOf(request, SITE.contact);
    expect(before).not.toContain('E2E Ärzteverband');
    expect(before).not.toContain(PROFILE);
    expect(JSON.stringify(await loadSocial())).not.toContain(PROFILE);

    await browserPage.getByRole('button', { name: /Fußzeile veröffentlichen/ }).click();
    await expect(browserPage.getByText('Die Fußzeile ist jetzt auf allen Seiten online.')).toBeVisible();
    await expect.poll(async () => footerOf(request, SITE.contact)).toContain('E2E Ärzteverband');
    const after = await footerOf(request, SITE.contact);
    expect(after).toContain(`href="${PROFILE}"`);
    expect(after).toContain('>Impressum</a>');
    expect(after).toContain('>Datenschutz</a>');
    expect((await loadFooter()).changed).toBe(false);

    await browserPage.goto(SITE.contact);
    await expect(browserPage.getByRole('list', { name: 'Social Media' }).getByRole('link', { name: 'Instagram' })).toHaveAttribute('rel', 'me noopener');
    expect(await violations(browserPage)).toEqual([]);
});

test('theFooterIsRefusedWhileItsPrivacyPageIsNotOnline', async ({ page: browserPage, request }) => {
    const { footer } = await loadFooter();
    // the test's page is a draft: chosen as privacy policy, the footer cannot go online
    await saveFooter({ ...footer, legal: { ...footer.legal, privacy: page.id } });
    await openEditor(browserPage);
    const online = await footerOf(request, SITE.contact);

    await browserPage.getByRole('button', { name: /Fußzeile veröffentlichen/ }).click();
    await expect(browserPage.getByText('Die Seite für Impressum oder Datenschutz ist noch nicht veröffentlicht. Bitte veröffentlichen Sie sie zuerst.'))
        .toBeVisible();
    expect(await footerOf(request, SITE.contact)).toBe(online);
    expect((await loadFooter()).changed).toBe(true);

    // the choice is in the footer's panel, among the pages
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await frame.getByRole('button', { name: 'Fußzeile', exact: true }).click();
    await expect(browserPage.getByLabel('Seite mit der Datenschutzerklärung')).toHaveValue(page.id);
    expect(await violations(browserPage)).toEqual([]);
});

test.describe('signed in as editorial team', () => {
    test.use({ extraHTTPHeaders: {} });

    test('theEditorialTeamSeesTheFooterWithoutAnythingToChange', async ({ browser }) => {
        // the person signed up here could not be removed as the only admin — a fresh website first needs its own (review.spec.js)
        test.skip(!(await hasAdminWhoCanSignIn()), 'the website has no admin of its own yet (scripts/docker.sh setup-code)');
        const suffix = Math.random().toString(36).slice(2, 7);
        const editor = await createUser(`E2E Redaktion ${suffix}`, 'EDITOR');
        const context = await browser.newContext({ locale: 'de-DE' });
        try {
            const asEditor = await context.newPage();
            await signUpWithPassword(asEditor, editor.inviteToken, `e2e-fuss-${suffix}`);
            await asEditor.goto(`/admin/pages/${page.id}`);
            const frame = asEditor.frameLocator('.cayu-editor__frame');
            await expect(frame.locator('footer')).toBeVisible();
            await expect(frame.locator('footer [data-cayu-footer]').first()).toBeAttached();
            await expect(frame.getByRole('button', { name: 'Baustein in der Fußzeile' })).toHaveCount(0);
            await expect(frame.locator('footer .cayu-edit-toolbar')).toHaveCount(0);
            await expect(asEditor.getByRole('button', { name: /Fußzeile veröffentlichen/ })).toHaveCount(0);

            // the page's own dialog offers no component of the footer
            await asEditor.getByRole('button', { name: 'Komponente einfügen' }).click();
            const dialog = asEditor.getByRole('dialog');
            await expect(dialog.getByRole('button', { name: /^Kurzer Text/ })).toHaveCount(0);
            await expect(dialog.getByRole('button', { name: /^Social Media/ })).toHaveCount(0);
            expect(await violations(asEditor)).toEqual([]);
        } finally {
            await context.close();
            await deleteUser(editor.user.id);
        }
    });
});
