/*
 * Latest posts: automatically the newest, or chosen by hand — added, moved, removed in the side panel; a new post
 * written right from there.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, loadPage, publishPage, uniqueSlug } from '../support/api.js';

let page;
const posts = [];
// unique per run — the browsers run side by side and each makes its own posts
let first;
let second;

test.beforeEach(async () => {
    first = `E2E Erster ${uniqueSlug('p')}`;
    second = `E2E Zweiter ${uniqueSlug('p')}`;
    for (const title of [first, second]) {
        const slug = uniqueSlug('e2e-beitrag');
        const post = await createPageWith(slug, { de: { slug, title } }, [], 'POST');
        await publishPage(post.id);
        posts.push(post);
    }
    page = await createPageWith(uniqueSlug('e2e-aktuelles'), { de: { title: 'Aktuelles' } },
        [{ type: 'latest-posts', id: 'posts', data: { heading: { de: 'Neuigkeiten' } } }]);
});

test.afterEach(async () => {
    await deletePage(page.id);
    for (const post of posts.splice(0)) {
        await deletePage(post.id);
    }
});

test('postsAreChosenByHandMovedAndRemoved', async ({ page: browserPage }) => {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame').locator('main');
    await frame.locator('[data-cayu-block="posts"]').hover();
    await frame.getByRole('button', { name: /Einstellungen/ }).click();
    const panel = browserPage.getByRole('complementary');
    const chosen = async () => (await loadPage(page.id)).content.blocks[0].data.posts ?? [];

    // automatically the newest — and a hint how many
    await expect(panel.getByText(/neuesten veröffentlichten Beiträge/)).toBeVisible();
    await expect(panel.getByLabel('Anzahl')).toBeVisible();

    await panel.getByLabel('Welche Beiträge').selectOption({ label: 'Selbst auswählen' });
    await expect(panel.getByText('Noch kein Beitrag ausgewählt.')).toBeVisible();
    // all chosen ones appear — no number to set
    await expect(panel.getByLabel('Anzahl')).toHaveCount(0);
    await panel.getByLabel('Beitrag hinzufügen').selectOption({ label: second });
    await expect.poll(chosen).toEqual([posts[1].id]);
    await panel.getByLabel('Beitrag hinzufügen').selectOption({ label: first });
    await expect.poll(chosen).toEqual([posts[1].id, posts[0].id]);

    // the preview shows exactly these, in this order
    const titles = frame.locator('[data-cayu-block="posts"] .cayu-post__title');
    await expect(titles).toHaveText([second, first]);

    await panel.getByRole('button', { name: `„${first}“ nach oben` }).click();
    await expect.poll(chosen).toEqual([posts[0].id, posts[1].id]);
    await expect(titles).toHaveText([first, second]);

    await panel.getByRole('button', { name: `„${second}“ entfernen` }).click();
    await expect.poll(chosen).toEqual([posts[0].id]);
    await expect(titles).toHaveText([first]);
});

test('newPostIsWrittenRightFromTheComponent', async ({ page: browserPage }) => {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame').locator('main');
    await frame.locator('[data-cayu-block="posts"]').hover();
    await frame.getByRole('button', { name: /Einstellungen/ }).click();
    const panel = browserPage.getByRole('complementary');
    await panel.getByLabel('Welche Beiträge').selectOption({ label: 'Selbst auswählen' });

    await panel.getByRole('button', { name: 'Neuer Beitrag' }).click();
    const dialog = browserPage.getByRole('dialog', { name: 'Neue Seite' });
    // already a post
    await expect(dialog.getByLabel('Art')).toHaveValue('POST');
    const title = `E2E Neu ${uniqueSlug('n')}`;
    await dialog.getByLabel('Titel').fill(title);
    await dialog.getByRole('button', { name: 'Anlegen' }).click();

    // the new post opens in the editor — and stands in the chosen posts of the page
    await expect(browserPage.getByRole('heading', { level: 1 })).toHaveText(title);
    const created = (await loadPage(page.id)).content.blocks[0].data.posts;
    expect(created).toHaveLength(1);
    const post = await loadPage(created[0]);
    expect(post.type).toBe('POST');
    posts.push(post);
});

test('shortTextIsTypedBelowThePostTitleAndShowsInTheList', async ({ page: browserPage, request }) => {
    // the first post of this test, opened in the editor
    await browserPage.goto(`/admin/pages/${posts[0].id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame').locator('main');
    const lead = frame.getByRole('textbox', { name: 'Kurztext — erscheint auch in der Beitragsliste' });
    await expect(lead).toBeVisible();
    await lead.click();
    await lead.pressSequentially('Vom 4. bis 15. August geschlossen.');
    await expect.poll(async () => (await loadPage(posts[0].id)).translations.de.description)
        .toBe('Vom 4. bis 15. August geschlossen.');

    // no hidden field for it in the page settings any more
    await browserPage.getByRole('button', { name: 'Seite' }).click();
    await expect(browserPage.getByRole('complementary').getByLabel('Beschreibung')).toHaveCount(0);

    // online: below the title and in the list
    await publishPage(posts[0].id);
    const post = await loadPage(posts[0].id);
    const html = await (await request.get(`/blog/${post.translations.de.slug}/`)).text();
    expect(html).toContain('<p class="cayu-post-lead">Vom 4. bis 15. August geschlossen.</p>');
    await publishPage(page.id);
    const list = await (await request.get(`/${(await loadPage(page.id)).translations.de.slug}/`)).text();
    expect(list).toContain('Vom 4. bis 15. August geschlossen.');
});
