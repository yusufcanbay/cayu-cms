import { describe, expect, it } from 'vitest';
import { formatLink, parseLink } from '../../src/shared/utils/linkTarget.js';

const ID = '0f8fad5b-d9cb-469f-a165-70867728950e';
const PAGES = [{ id: ID, path: '/kontakt/' }];
const pathOf = (page) => page.path;

describe('linkTarget', () => {
    it('readsEveryKindOfLink', () => {
        expect(parseLink(`page:${ID}`)).toEqual({ kind: 'page', pageId: ID, text: '' });
        expect(parseLink('tel:+49301234')).toEqual({ kind: 'phone', pageId: null, text: '+49301234' });
        expect(parseLink('mailto:praxis@example.org')).toEqual({ kind: 'email', pageId: null, text: 'praxis@example.org' });
        expect(parseLink('https://example.org')).toEqual({ kind: 'web', pageId: null, text: 'https://example.org' });
        expect(parseLink(null)).toEqual({ kind: 'page', pageId: null, text: '' });
    });

    it('readsAndStoresThePhoneAndMailOfTheWebsite', () => {
        expect(parseLink('site:phone')).toEqual({ kind: 'phone', pageId: null, text: '', site: true });
        expect(parseLink('site:email')).toEqual({ kind: 'email', pageId: null, text: '', site: true });
        expect(formatLink({ kind: 'phone', site: true, text: '' })).toEqual({ value: 'site:phone' });
        expect(formatLink({ kind: 'email', site: true })).toEqual({ value: 'site:email' });
        // another number typed: that one
        expect(formatLink({ kind: 'phone', site: false, text: '030 1' })).toEqual({ value: 'tel:0301' });
        // the website has no own web address or page
        expect(formatLink({ kind: 'web', site: true, text: 'www.example.org' })).toEqual({ value: 'https://www.example.org' });
    });

    it('turnsAnAddressOfAPageFromBeforeIntoThatPage', () => {
        expect(parseLink('/kontakt/', PAGES, pathOf)).toEqual({ kind: 'page', pageId: ID, text: '' });
        expect(parseLink('/gibt-es-nicht/', PAGES, pathOf)).toEqual({ kind: 'web', pageId: null, text: '/gibt-es-nicht/' });
    });

    it('storesAPageByItsIdAndPhoneNumbersWithoutSpaces', () => {
        expect(formatLink({ kind: 'page', pageId: ID })).toEqual({ value: `page:${ID}` });
        expect(formatLink({ kind: 'page', pageId: null })).toEqual({ error: 'page' });
        expect(formatLink({ kind: 'phone', text: '+49 (30) 123-45 67' })).toEqual({ value: 'tel:+49301234567' });
        expect(formatLink({ kind: 'phone', text: 'Praxis' })).toEqual({ error: 'phone' });
    });

    it('checksEmailAndWebsiteAndAddsHttpsToAPlainAddress', () => {
        expect(formatLink({ kind: 'email', text: ' praxis@example.org ' })).toEqual({ value: 'mailto:praxis@example.org' });
        expect(formatLink({ kind: 'email', text: 'praxis' })).toEqual({ error: 'email' });
        expect(formatLink({ kind: 'web', text: 'www.example.org' })).toEqual({ value: 'https://www.example.org' });
        expect(formatLink({ kind: 'web', text: 'https://example.org/a?b=1' })).toEqual({ value: 'https://example.org/a?b=1' });
        expect(formatLink({ kind: 'web', text: '/kontakt/' })).toEqual({ value: '/kontakt/' });
        expect(formatLink({ kind: 'web', text: 'javascript:alert(1)' })).toEqual({ error: 'web' });
        expect(formatLink({ kind: 'web', text: 'hallo' })).toEqual({ error: 'web' });
    });
});
