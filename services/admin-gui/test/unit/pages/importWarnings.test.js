import { describe, expect, it } from 'vitest';
import { importWarningText } from '../../../src/domains/pages/entity/ImportWarnings.js';

/** A stand-in for get(): the key and its values, so a test sees which text was asked with what. */
const get = (key, values = {}) => `${key}${JSON.stringify(values)}`;

describe('importWarningText', () => {
    it('fills the text of its kind with its values', () => {
        expect(importWarningText({ kind: 'shortcodeRemoved', values: { name: 'gallery' } }, get))
            .toBe('import.warning.shortcodeRemoved{"name":"gallery"}');
    });

    it('names a menu of CaYu in the language of the admin, a WordPress menu by its own name', () => {
        expect(importWarningText({ kind: 'menuHasEntries', values: { menu: 'MAIN' } }, get))
            .toBe('import.warning.menuHasEntries{"menu":"menu.MAIN{}"}');
        expect(importWarningText({ kind: 'menuUnknown', values: { menu: 'Extras' } }, get))
            .toBe('import.warning.menuUnknown{"menu":"Extras"}');
    });

    it('puts the page it is on in front', () => {
        expect(importWarningText({ kind: 'tableAsText', values: { page: 'Team' } }, get))
            .toBe('import.onPage{"page":"Team","text":"import.warning.tableAsText{\\"page\\":\\"Team\\"}"}');
    });
});
