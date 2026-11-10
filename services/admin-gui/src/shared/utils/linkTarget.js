import { SITE_LINK } from '../contracts.js';

/*
 * Where a link leads, as people choose it: a page of the website, a phone number, an e-mail address or another website.
 * Stored as "page:<id>" (the website puts in the page's address in each language), "tel:…", "mailto:…" or the address —
 * or the phone or mail of the website itself ("site:phone", "site:email"): it follows when its address changes.
 */

export const LINK_KINDS = ['page', 'phone', 'email', 'web'];

const PAGE_PREFIX = 'page:';
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

/**
 * The stored value as a choice: { kind, pageId, text }. An address of a page from before ("/kontakt/") becomes that
 * page when one has it — pathOf(page) gives a page's address.
 */
export function parseLink(value, pages = [], pathOf = () => null) {
    const link = (value ?? '').trim();
    const own = Object.keys(SITE_LINK).find(kind => SITE_LINK[kind] === link);
    if (own) {
        return { kind: own, pageId: null, text: '', site: true };
    }
    if (link.startsWith(PAGE_PREFIX)) {
        return { kind: 'page', pageId: link.slice(PAGE_PREFIX.length), text: '' };
    }
    if (link.startsWith('/')) {
        const page = pages.find(candidate => pathOf(candidate) === link);
        if (page) {
            return { kind: 'page', pageId: page.id, text: '' };
        }
        return { kind: 'web', pageId: null, text: link };
    }
    if (/^tel:/i.test(link)) {
        return { kind: 'phone', pageId: null, text: link.slice(4) };
    }
    if (/^mailto:/i.test(link)) {
        return { kind: 'email', pageId: null, text: link.slice(7) };
    }
    return { kind: link ? 'web' : 'page', pageId: null, text: link };
}

/**
 * The choice as the value to store — or { error } with the key of the message (editor.linkTarget.errors.*) when it is
 * not one yet.
 */
export function formatLink({ kind, pageId, text, site }) {
    const typed = (text ?? '').trim();
    if (site && SITE_LINK[kind]) {
        return { value: SITE_LINK[kind] };
    }
    if (kind === 'page') {
        return pageId ? { value: PAGE_PREFIX + pageId } : { error: 'page' };
    }
    if (kind === 'phone') {
        // spaces, dashes, slashes and brackets are only for reading — the link keeps + and digits
        const number = typed.replace(/[\s\-/().]/g, '');
        return /^\+?\d{3,20}$/.test(number) ? { value: `tel:${number}` } : { error: 'phone' };
    }
    if (kind === 'email') {
        return EMAIL.test(typed) ? { value: `mailto:${typed}` } : { error: 'email' };
    }
    if (typed.startsWith('/') && !typed.startsWith('//')) {
        return { value: typed };
    }
    // "www.example.org" is meant as a website
    const address = /^[a-z][a-z0-9+.-]*:/i.test(typed) ? typed : `https://${typed}`;
    try {
        const url = new URL(address);
        if ((url.protocol === 'https:' || url.protocol === 'http:') && url.hostname.includes('.')) {
            return { value: address };
        }
    } catch {
        // not an address
    }
    return { error: 'web' };
}
