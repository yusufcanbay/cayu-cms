import { easyView } from '../../../shared/utils/views.js';
import { PAGE_TYPE, SITE_SECTIONS } from '../../../shared/contracts.js';

/*
 * Links in a preview of the website: which page (and language view) a link of the website leads to. Same addresses as
 * SitePaths on the server — the default language at the root, others below /<language>/, easy language one segment
 * further (/leichte-sprache/), posts below …/blog/.
 */

/** Addresses of the website that are no pages (search, list of posts, after sending a form). */
const RESERVED = new Set(SITE_SECTIONS);

/**
 * @param {string} href the link as written in the page (/kontakt/, /en/contact/, /leichte-sprache/kontakt/ …)
 * @param {Array} pages all pages with their translations ({ id, type, translations: { de: { slug } }, views })
 * @param {string} homeId id of the home page
 * @param {object} site { defaultLanguage, languages, easyLanguages }
 * @returns {{ page: object, view: string } | null} null for links leaving the website and unknown addresses
 */
export function pageOfLink(href, pages, homeId, site) {
    if (!href.startsWith('/') || href.startsWith('//')) {
        return null;
    }
    const segments = href.split(/[?#]/)[0].split('/').filter(Boolean).map(decodeURIComponent);
    let language = site.defaultLanguage;
    if (segments.length && segments[0] !== site.defaultLanguage && (site.languages ?? []).includes(segments[0])) {
        language = segments.shift();
    }
    // easy language: a segment before the page (or alone, for the home page) that is no page and nothing reserved
    const slugOf = (page) => page.translations?.[language]?.slug;
    let easy = false;
    if ((site.easyLanguages ?? []).includes(language) && segments.length && !RESERVED.has(segments[0])
        && (segments.length > 1 || !pages.some(page => slugOf(page) === segments[0]))) {
        segments.shift();
        easy = true;
    }
    const view = easy ? easyView(language) : language;
    let page;
    if (segments.length === 0) {
        page = pages.find(candidate => candidate.id === homeId);
    } else {
        const post = segments.length === 2 && segments[0] === 'blog';
        const slug = segments[segments.length - 1];
        if (segments.length > 2 || (segments.length === 2 && !post)) {
            return null;
        }
        page = pages.find(candidate => slugOf(candidate) === slug && (candidate.type === PAGE_TYPE.POST) === post);
    }
    if (!page || !(page.translations?.[language])) {
        return null;
    }
    return { page, view };
}
