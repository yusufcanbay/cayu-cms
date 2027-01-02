/*
 * Hero with the image as background: darkened so light text stays readable on any photo, a short CSS animation
 * (once, 5 seconds — WCAG 2.2.2), none with "reduce motion"; switched in the editor's side panel.
 */
import { test, expect } from '@playwright/test';
import { createPageWith, deleteMedia, deletePage, loadPage, publishPage, uniqueSlug, uploadMedia } from '../support/api.js';
import { png } from '../support/images.js';
import { violations } from '../support/axe.js';

let page;
let photo;
// further images of a test, deleted after its page
let more = [];

/** A hero with a white "photo" — the worst case for light text. */
async function heroPage(options) {
    photo = await uploadMedia('e2e-weiss.png', png(1600, 900, [255, 255, 255]), { de: 'Blick in die Praxis' });
    page = await createPageWith(uniqueSlug('e2e-hero'), { de: { title: 'Hero' } }, [
        { type: 'hero', id: 'hero', data: { heading: { de: 'Willkommen in Musterstadt' }, text: { de: 'Wir sind für Sie da.' },
            image: photo.id, buttonLabel: { de: 'Termin' }, buttonLink: '/kontakt/' }, options },
    ]);
}

test.afterEach(async () => {
    await deletePage(page.id);
    for (const medium of [photo, ...more]) {
        await deleteMedia(medium.id);
    }
    more = [];
});

test('backgroundImageMovesOnceAndKeepsTheTextReadable', async ({ page: browser }) => {
    await heroPage({ imageStyle: 'cover', motion: 'zoom' });
    await publishPage(page.id);
    await browser.goto(`/${page.translations.de.slug}/`);
    const hero = browser.locator('.cayu-hero--cover');
    await expect(hero.getByRole('heading', { level: 1, name: 'Willkommen in Musterstadt' })).toBeVisible();

    // by default the whole width and almost the window's height
    const box = await hero.boundingBox();
    const viewport = browser.viewportSize();
    expect(box.width).toBe(viewport.width);
    expect(box.height).toBeGreaterThanOrEqual(viewport.height * 0.8);

    // once, 5 seconds — no pause control needed (WCAG 2.2.2)
    const motion = await browser.locator('.cayu-hero__backdrop').evaluate(img => {
        const style = getComputedStyle(img);
        return [style.animationName, style.animationDuration, style.animationIterationCount];
    });
    expect(motion).toEqual(['cayu-hero-zoom', '5s', '1']);

    // the text on the scrim over a white image: at least 4.5:1
    const ratio = await hero.evaluate(section => {
        const rgb = (value) => value.match(/[\d.]+/g).map(Number);
        const [red, green, blue, alpha = 1] = rgb(getComputedStyle(section, '::before').backgroundColor);
        const over = [red, green, blue].map(channel => channel * alpha + 255 * (1 - alpha));
        const text = rgb(getComputedStyle(section.querySelector('h1')).color);
        const luminance = (channels) => {
            const [linearRed, linearGreen, linearBlue] = channels.map(channel => channel / 255).map(channel => (channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4));
            return 0.2126 * linearRed + 0.7152 * linearGreen + 0.0722 * linearBlue;
        };
        const [light, dark] = [luminance(text), luminance(over)].sort((first, second) => second - first);
        return (light + 0.05) / (dark + 0.05);
    });
    expect(ratio).toBeGreaterThanOrEqual(4.5);

    expect(await violations(browser)).toEqual([]);
});

/** From this width on (64rem) the text may stay on half of it; one pixel less is too narrow. */
const HALF_TEXT_FROM = 1024;
const WINDOW_HEIGHT = 800;

/** How much of the room inside the hero the text takes (1 = all of it). */
async function textShare(browser) {
    return browser.locator('.cayu-hero--cover .cayu-hero__text').evaluate(text => {
        const inner = getComputedStyle(text.parentElement);
        const room = text.parentElement.clientWidth - parseFloat(inner.paddingLeft) - parseFloat(inner.paddingRight);
        return text.getBoundingClientRect().width / room;
    });
}

test('textStaysOnHalfTheWidthOnlyOnLargeScreens', async ({ page: browser }) => {
    await heroPage({ imageStyle: 'cover', textWidth: 'half' });
    await publishPage(page.id);
    await browser.setViewportSize({ width: HALF_TEXT_FROM, height: WINDOW_HEIGHT });
    await browser.goto(`/${page.translations.de.slug}/`);
    expect(await textShare(browser)).toBeCloseTo(0.5, 2);

    await browser.setViewportSize({ width: HALF_TEXT_FROM - 1, height: WINDOW_HEIGHT });
    expect(await textShare(browser)).toBeCloseTo(1, 2);
});

test('textUsesTheWholeWidthWithoutAChoice', async ({ page: browser }) => {
    await heroPage({ imageStyle: 'cover' });
    await publishPage(page.id);
    await browser.setViewportSize({ width: HALF_TEXT_FROM, height: WINDOW_HEIGHT });
    await browser.goto(`/${page.translations.de.slug}/`);
    expect(await textShare(browser)).toBeCloseTo(1, 2);
});

test('moreImagesChangeAndCanBePaused', async ({ page: browser }) => {
    photo = await uploadMedia('e2e-bild1.png', png(1600, 900, [200, 60, 60]), { de: 'Empfang' });
    more = [];
    for (const [name, colour] of [['Wartezimmer', [60, 160, 60]], ['Behandlungsraum', [60, 60, 200]], ['Labor', [160, 160, 60]]]) {
        more.push(await uploadMedia(`e2e-${name}.png`, png(1600, 900, colour), { de: name }));
    }
    page = await createPageWith(uniqueSlug('e2e-hero-wechsel'), { de: { title: 'Hero' } }, [
        { type: 'hero', id: 'hero', data: { heading: { de: 'Willkommen' }, image: photo.id,
            slides: more.map(medium => ({ image: medium.id })) }, options: { imageStyle: 'cover' } }]);
    await publishPage(page.id);
    await browser.goto(`/${page.translations.de.slug}/`);

    // four images: a cycle of 4 × 6 s, each starting 6 s after the one before (crossfading 1 s earlier)
    const images = browser.locator('.cayu-hero--cover .cayu-hero__backdrop');
    await expect(images).toHaveCount(4);
    const timing = await images.evaluateAll(list => list.map(img => {
        const style = getComputedStyle(img);
        return [style.animationName, style.animationDuration, style.animationIterationCount, style.animationDelay];
    }));
    expect(timing).toEqual([
        ['cayu-hero-slide-4', '24s', 'infinite', '-1s'],
        ['cayu-hero-slide-4', '24s', 'infinite', '5s'],
        ['cayu-hero-slide-4', '24s', 'infinite', '11s'],
        ['cayu-hero-slide-4', '24s', 'infinite', '17s']]);

    // endless, so it can be paused (WCAG 2.2.2) — a checkbox, no JavaScript needed
    await browser.getByRole('checkbox', { name: 'Bildwechsel anhalten' }).check();
    await expect.poll(() => images.first().evaluate(img => getComputedStyle(img).animationPlayState)).toBe('paused');
    expect(await violations(browser)).toEqual([]);
});

test('aSingleImageHasNoPauseControl', async ({ page: browser }) => {
    await heroPage({ imageStyle: 'cover' });
    await publishPage(page.id);
    await browser.goto(`/${page.translations.de.slug}/`);
    await expect(browser.getByRole('checkbox', { name: 'Bildwechsel anhalten' })).toBeHidden();
    const name = await browser.locator('.cayu-hero__backdrop').evaluate(img => getComputedStyle(img).animationName);
    expect(name).toBe('cayu-hero-zoom');
});

test.describe('with reduced motion', () => {
    test.use({ reducedMotion: 'reduce' });

    test('backgroundImageStandsStill', async ({ page: browser }) => {
        await heroPage({ imageStyle: 'cover', motion: 'pan' });
        await publishPage(page.id);
        await browser.goto(`/${page.translations.de.slug}/`);
        const name = await browser.locator('.cayu-hero__backdrop').evaluate(img => getComputedStyle(img).animationName);
        expect(name).toBe('none');
    });

    test('changingImagesShowOnlyTheFirstWithoutControl', async ({ page: browser }) => {
        photo = await uploadMedia('e2e-bild1.png', png(1600, 900, [200, 60, 60]), { de: 'Empfang' });
        const second = await uploadMedia('e2e-bild2.png', png(1600, 900, [60, 160, 60]), { de: 'Wartezimmer' });
        more = [second];
        page = await createPageWith(uniqueSlug('e2e-hero-ruhig'), { de: { title: 'Hero' } }, [
            { type: 'hero', id: 'hero', data: { heading: { de: 'Willkommen' }, image: photo.id, slides: [{ image: second.id }] },
                options: { imageStyle: 'cover' } }]);
        await publishPage(page.id);
        await browser.goto(`/${page.translations.de.slug}/`);
        const opacities = await browser.locator('.cayu-hero__backdrop').evaluateAll(images => images.map(img => getComputedStyle(img).opacity));
        expect(opacities).toEqual(['1', '0']);
        await expect(browser.getByRole('checkbox', { name: 'Bildwechsel anhalten' })).toBeHidden();
    });
});

test('headingTextAndButtonCanBeHidden', async ({ page: browser }) => {
    await heroPage({ imageStyle: 'cover', hideHeading: true, hideText: true, hideButton: true });
    await publishPage(page.id);
    await browser.goto(`/${page.translations.de.slug}/`);
    // the heading stays for screen readers and search engines — only not visible
    const heading = browser.getByRole('heading', { level: 1, name: 'Willkommen in Musterstadt' });
    await expect(heading).toBeAttached();
    expect((await heading.boundingBox()).width).toBeLessThanOrEqual(1);
    await expect(browser.getByText('Wir sind für Sie da.')).toHaveCount(0);
    await expect(browser.getByRole('link', { name: 'Termin' })).toHaveCount(0);
    expect(await violations(browser)).toEqual([]);

    // in the editor all three show faded and can be switched on again
    await browser.goto(`/admin/pages/${page.id}`);
    const frame = browser.frameLocator('.cayu-editor__frame').locator('main');
    await expect(frame.locator('.cayu-hero__part--hidden')).toHaveCount(3);
    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: /^Einstellungen von / }).click();
    await browser.getByRole('complementary').getByLabel('Text ausblenden').uncheck();
    await expect(frame.locator('.cayu-hero__part--hidden')).toHaveCount(2);
    await expect.poll(async () => (await loadPage(page.id)).content.blocks[0].options.hideText ?? null).toBeNull();
});

test('imageBecomesTheBackgroundInTheEditor', async ({ page: browser }) => {
    await heroPage({});
    await browser.goto(`/admin/pages/${page.id}`);
    const frame = browser.frameLocator('.cayu-editor__frame').locator('main');
    await expect(frame.locator('.cayu-hero__image')).toBeVisible();
    await frame.locator('[data-cayu-block="hero"]').hover();
    await frame.getByRole('button', { name: /^Einstellungen von / }).click();
    const panel = browser.getByRole('complementary');
    await panel.getByLabel('Bildanordnung').selectOption({ label: 'Als Hintergrund' });
    await panel.getByLabel('Bewegung (Hintergrundbild)').selectOption({ label: 'Sanftes Gleiten' });
    await panel.getByLabel('Größe (Hintergrundbild)').selectOption({ label: 'Als Kachel' });
    await expect(frame.locator('.cayu-hero--cover.cayu-hero--motion-pan.cayu-hero--tile')).toBeVisible();
    await expect.poll(async () => (await loadPage(page.id)).content.blocks[0].options)
        .toMatchObject({ imageStyle: 'cover', motion: 'pan', coverSize: 'tile' });
});
