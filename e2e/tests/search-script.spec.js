import { readFileSync } from 'node:fs';
import { expect, test } from '@playwright/test';

/*
 * The search page when things do not go smoothly: the index cannot be loaded or comes late, special characters. The real script, template, styles and
 * words from services/ on a page of its own — search.spec.js tries the search on the published website.
 */

const read = path => readFileSync(new URL(`../../services/${path}`, import.meta.url), 'utf8');
const PAGE = 'http://search.test/search/';
const INDEX = `${PAGE}index.json`;
const FILLER = 'Straße '.repeat(100);
const ENTRIES = [
    { title: 'Kontakt', url: '/kontakt/', description: 'So erreichen Sie uns', text: 'Telefon' },
    { title: 'Preise', url: '/preise/', description: '', text: `${FILLER}Hier steht das Zauberwort mitten im Text. ${FILLER}` },
];

function searchPage() {
    const words = Object.fromEntries(read('core/src/main/resources/messages/site_de.properties').split('\n')
        .filter(line => line.includes('=')).map(line => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]));
    const body = read('themes/basis/search.html').replace(/\{#for[\s\S]*?\{\/for\}/, '').replace('{indexUrl}', 'index.json').replace('{searchHref}', '')
        .replace(/\{site:(\w+)\}/g, (_, key) => words[key]);
    return `<!doctype html><html lang="de"><head><title>Suche</title><style>${read('themes/basis/theme.css')}</style></head>
        <body>${body}<script src="/search.js"></script></body></html>`;
}

/** answerIndex: how the server answers the request for the index. */
async function open(page, answerIndex, query = '') {
    await page.route('http://search.test/**', (route) => {
        const { pathname } = new URL(route.request().url());
        return pathname === '/search.js'
            ? route.fulfill({ contentType: 'text/javascript', body: read('core/src/main/resources/site-assets/search.js') })
            : route.fulfill({ contentType: 'text/html; charset=utf-8', body: searchPage() });
    });
    await page.route(INDEX, answerIndex);
    await page.goto(PAGE + query);
}

async function search(page, words) {
    await page.getByRole('searchbox').fill(words);
    await page.getByRole('searchbox').press('Enter');
}

const hits = page => page.locator('[data-search-results] li');
const FAILED = /^Die Suche lässt sich gerade nicht laden\./;

test('anIndexThatIsNotThereIsSaidAndTheNextSearchTriesAgain', async ({ page }) => {
    let there = false;
    await open(page, route => there ? route.fulfill({ json: ENTRIES }) : route.fulfill({ status: 404, contentType: 'text/html', body: 'nicht da' }));
    await search(page, 'kontakt');
    await expect(page.getByRole('status')).toHaveText(FAILED);
    there = true;
    await search(page, 'kontakt');
    await expect(page.getByRole('status')).toHaveText('1 Treffer für „kontakt“');
});

test('withoutNetworkTheSearchSaysSo', async ({ page }) => {
    await open(page, route => route.abort(), '?q=kontakt');
    await expect(page.getByRole('status')).toHaveText(FAILED);
});

test('onlyTheLastOfTwoQuickSearchesShows', async ({ page }) => {
    let answer;
    const waiting = new Promise(resolve => answer = resolve);
    await open(page, async (route) => {
        await waiting;
        await route.fulfill({ json: ENTRIES });
    });
    await search(page, 'preise');
    await search(page, 'kontakt');
    answer();
    await expect(page.getByRole('status')).toHaveText('1 Treffer für „kontakt“');
    await expect(hits(page)).toHaveCount(1);
});

test('dollarSignsAreShownAsTyped', async ({ page }) => {
    await open(page, route => route.fulfill({ json: ENTRIES }));
    await search(page, '10 $& $1');
    await expect(page.getByRole('status')).toContainText('Keine Treffer für „10 $& $1“.');
});

test('theExcerptShowsTheWordAlsoAfterManySharpS', async ({ page }) => {
    await open(page, route => route.fulfill({ json: ENTRIES }));
    await search(page, 'zauberwort');
    await expect(hits(page)).toContainText('Zauberwort');
});

test('withoutHitsTheListIsGoneAlsoForScreenReaders', async ({ page }) => {
    await open(page, route => route.fulfill({ json: ENTRIES }));
    await expect(page.locator('[data-search-results]')).toHaveCSS('display', 'none');
});
