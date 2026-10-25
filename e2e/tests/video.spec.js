/*
 * Video: own file without metadata, subtitles per language, written version — on the website and in the editor.
 */
import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { createPageWith, deleteMedia, deletePage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { LOCATION, phoneMp4, vtt } from '../support/videos.js';

const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

let page;
let media = [];
let name;

test.beforeEach(async () => {
    // own names per run — the browsers run in parallel and all see the same media library
    name = uniqueSlug('e2e');
    media = [
        await uploadMedia(`${name}.mp4`, phoneMp4(), {}, 'video/mp4'),
        await uploadMedia(`${name}.vtt`, vtt('Willkommen in der Praxis.'), {}, 'text/vtt'),
    ];
    page = await createPageWith(uniqueSlug('e2e-video'), { de: { title: 'Video' } }, [
        { type: 'video', id: 'video', data: { video: media[0].id, captions: { de: media[1].id },
            title: { de: 'So läuft die Sprechstunde' }, transcript: { de: 'Frau Dr. Muster begrüßt Sie am Empfang.' } } },
    ]);
});

test.afterEach(async () => {
    await deletePage(page.id);
    for (const medium of media) {
        await deleteMedia(medium.id);
    }
});

test('videoWithSubtitlesOnTheWebsite', async ({ page: browserPage, request }) => {
    expect(media[0].mimeType).toBe('video/mp4');
    expect(media[1].mimeType).toBe('text/vtt');
    await publishPage(page.id);
    await browserPage.goto(`/${page.translations.de.slug}/`);

    const video = browserPage.locator('video');
    await expect(video).toHaveAttribute('controls', '');
    await expect(video).not.toHaveAttribute('autoplay');
    const src = await video.locator('source').getAttribute('src');
    const track = browserPage.locator('track[kind="captions"]');
    await expect(track).toHaveAttribute('srclang', 'de');

    // served with the right types; the place of recording is gone
    const file = await request.get(src);
    expect(file.headers()['content-type']).toBe('video/mp4');
    expect((await file.body()).toString('latin1')).not.toContain(LOCATION);
    const subtitles = await request.get(await track.getAttribute('src'));
    expect(subtitles.headers()['content-type']).toMatch(/^text\/vtt/);

    await browserPage.getByText('Textfassung des Videos').click();
    await expect(browserPage.getByText('Frau Dr. Muster begrüßt Sie am Empfang.')).toBeVisible();

    const result = await new AxeBuilder({ page: browserPage }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});

test('subtitlesAreChosenInTheSidePanel', async ({ page: browserPage }) => {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await frame.locator('[data-cayu-block="video"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Video' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await expect(panel.getByText(`${name}.vtt`)).toBeVisible();

    await panel.getByRole('button', { name: 'Ändern', exact: true }).nth(1).click();
    const picker = browserPage.getByRole('dialog', { name: 'Untertitel auswählen' });
    await expect(picker.getByRole('button', { name: `${name}.vtt` })).toBeVisible();
    // only subtitles to choose from — no videos, no images
    await expect(picker.getByRole('button', { name: `${name}.mp4` })).toHaveCount(0);
    await picker.getByRole('button', { name: 'Abbrechen' }).click();

    const result = await new AxeBuilder({ page: browserPage }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});

test('editorNotesAVideoWithoutSubtitles', async ({ page: browserPage }) => {
    await browserPage.goto(`/admin/pages/${page.id}`);
    const frame = browserPage.frameLocator('.cayu-editor__frame');
    await expect(frame.locator('[data-cayu-block="video"]')).toBeVisible();
    await expect(frame.locator('.cayu-edit-notice')).toHaveCount(0);

    await frame.locator('[data-cayu-block="video"]').hover();
    await frame.getByRole('button', { name: 'Einstellungen von Video' }).click();
    const panel = browserPage.getByRole('complementary', { name: 'Einstellungen' });
    await panel.getByRole('button', { name: 'Entfernen', exact: true }).nth(1).click();

    await expect(frame.locator('.cayu-edit-notice')).toContainText('Dieses Video hat für DE keine Untertitel.');
    await expect(panel.getByText('Dieses Video hat für DE keine Untertitel.')).toBeVisible();
    const result = await new AxeBuilder({ page: browserPage }).withTags(WCAG_AA).analyze();
    expect(result.violations.map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(' | ')}`)).toEqual([]);
});
