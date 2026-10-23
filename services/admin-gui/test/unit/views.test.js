import { describe, expect, it } from 'vitest';
import { siteViews, isEasy, baseLanguage, pageTitle, publicPath } from '../../src/shared/utils/views.js';

describe('views', () => {
    it('listsLanguagesWithTheirEasyVariant', () => {
        expect(siteViews({ languages: ['de', 'en'], easyLanguages: ['de'] })).toEqual(['de', 'de-x-easy', 'en']);
        expect(siteViews(null)).toEqual(['de']);
    });

    it('knowsTheEasyVariant', () => {
        expect(isEasy('de-x-easy')).toBe(true);
        expect(baseLanguage('de-x-easy')).toBe('de');
        expect(baseLanguage('en')).toBe('en');
    });

    it('prefersTheDefaultLanguageForTheTitle', () => {
        const page = { translations: { en: { title: 'Services' }, de: { title: 'Leistungen' } } };
        expect(pageTitle(page, 'de')).toBe('Leistungen');
        expect(pageTitle(page, 'fr')).toBe('Services');
    });

    it('buildsThePublicAddress', () => {
        const page = { id: 'p1', type: 'PAGE', translations: { de: { slug: 'kontakt' } } };
        expect(publicPath(page, 'de', null)).toBe('/kontakt/');
        expect(publicPath(page, 'de', 'p1')).toBe('/');
        expect(publicPath({ ...page, type: 'POST' }, 'de', null)).toBe('/blog/kontakt/');
        expect(publicPath(page, 'en', null)).toBeNull();
    });
});
