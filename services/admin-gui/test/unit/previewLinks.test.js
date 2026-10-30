import { describe, expect, it } from 'vitest';
import { pageOfLink } from '../../src/domains/design/control/PreviewLinks.js';

const site = { defaultLanguage: 'de', languages: ['de', 'en'], easyLanguages: ['de'] };
const home = { id: 'h', type: 'PAGE', translations: { de: { slug: 'start' }, en: { slug: 'home' } } };
const contact = { id: 'k', type: 'PAGE', translations: { de: { slug: 'kontakt' }, en: { slug: 'contact' } } };
const post = { id: 'p', type: 'POST', translations: { de: { slug: 'neu' } } };
const pages = [home, contact, post];
const open = (href) => pageOfLink(href, pages, 'h', site);

describe('pageOfLink', () => {
    it('finds pages of the default language at the root', () => {
        expect(open('/')).toEqual({ page: home, view: 'de' });
        expect(open('/kontakt/')).toEqual({ page: contact, view: 'de' });
        expect(open('/kontakt/#anfahrt')).toEqual({ page: contact, view: 'de' });
    });

    it('finds other languages, easy language and posts', () => {
        expect(open('/en/contact/')).toEqual({ page: contact, view: 'en' });
        expect(open('/en/')).toEqual({ page: home, view: 'en' });
        expect(open('/leichte-sprache/kontakt/')).toEqual({ page: contact, view: 'de-x-easy' });
        expect(open('/leichte-sprache/')).toEqual({ page: home, view: 'de-x-easy' });
        expect(open('/blog/neu/')).toEqual({ page: post, view: 'de' });
    });

    it('leaves other links alone', () => {
        expect(open('https://example.org/')).toBeNull();
        expect(open('//example.org/kontakt/')).toBeNull();
        expect(open('/search/')).toBeNull();
        expect(open('/blog/')).toBeNull();
        expect(open('/en/kontakt/')).toBeNull();
    });
});
