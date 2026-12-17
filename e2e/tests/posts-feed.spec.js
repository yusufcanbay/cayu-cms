/*
 * The feed of the posts (ticket #10): a published post is in /blog/feed.xml, which comes as application/atom+xml, and every page of the view
 * names the feed in its head — so a feed app finds it from the address of the website.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deletePage, publishPage, uniqueSlug } from '../support/api.js';

const OK = 200;

test('aPublishedPostIsInTheFeedNamedOnEveryPage', async ({ page }) => {
    const slug = uniqueSlug('e2e-feed');
    const title = `E2E Feed ${slug}`;
    const post = await createPageWith(slug, { de: { slug, title, description: 'Kurz & knapp' } }, [], 'POST');
    try {
        await publishPage(post.id);
        await page.goto(`/blog/${slug}/`);
        await expect(page.locator('link[rel="alternate"][type="application/atom+xml"]')).toHaveAttribute('href', '/blog/feed.xml');

        const feed = await page.request.get('/blog/feed.xml');
        expect(feed.status()).toBe(OK);
        expect(feed.headers()['content-type']).toContain('application/atom+xml');
        const xml = await feed.text();
        expect(xml).toContain(`<title>${title}</title>`);
        expect(xml).toContain('<summary>Kurz &amp; knapp</summary>');
        expect(xml).toContain(`/blog/${slug}/"/>`);
    } finally {
        await deletePage(post.id);
    }
});
