import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import * as contracts from '../../src/shared/contracts.js';
import ENUMS from '../../../contracts/enums.json' with { type: 'json' };
import FORMS from '../../../contracts/forms.json' with { type: 'json' };
import DESIGN from '../../../design-system/design-choices.json' with { type: 'json' };
import de from '../../src/lang/de.js';
import en from '../../src/lang/en.js';

/*
 * The admin compares with values core sends (MENU.MAIN, PAGE_STATUS.DRAFT …) and shows a text for each. Both come from
 * files shared with core (services/contracts/, design-system/design-choices.json) — core checks its side.
 * Here: every name the admin uses exists (a renamed value fails here, not silently in the browser), and every value
 * has its text in both languages.
 */
const SRC = join(import.meta.dirname, '../../src');
const CONSTANTS = Object.keys(contracts).filter(name => name !== 'named');
// a constant with one of its names: "MENU.MAIN" ✓, "FIELD_KIND.RICHTEXT" ✓, "MENU.main" ✗, "menu.MAIN" ✗
const USE = new RegExp(`\\b(${CONSTANTS.join('|')})\\.([A-Z][A-Z0-9_]*)\\b`, 'g');

/** Where the admin shows a text per value ("*" = the value) and the values. */
const TEXTS = [
    ['audit.actions.*', ENUMS.auditAction],
    ['editor.versions.reason.*', ENUMS.revisionReason],
    ['users.roles.*', ENUMS.role],
    ['pages.type.*', ENUMS.pageType],
    ['menu.*', ENUMS.menu],
    ['menu.*Hint', ENUMS.menu],
    ['accessibility.statement.statuses.*', ENUMS.statementStatus],
    ['settings.country.addressOrders.*', ENUMS.addressOrder],
    ['accessibility.words.*', ENUMS.wordKind],
    // a map is made from the address, not chosen
    ['media.pick.*', ENUMS.mediaKind.filter(kind => kind !== contracts.MEDIA_KIND.MAP)],
    ['media.drop.hints.*', ENUMS.mediaKind.filter(kind => kind !== contracts.MEDIA_KIND.MAP)],
    ['forms.types.*', FORMS.fieldTypes],
    ['forms.builder.conditionTypes.*', FORMS.conditionTypes],
    ['forms.builder.conditionShort.*', FORMS.conditionTypes],
    ['forms.autocompleteOptions.*', FORMS.autocomplete],
    ['design.nav.*', DESIGN.nav.values],
    ['design.navHint.*', DESIGN.nav.values],
    ['design.schemes.*.name', DESIGN.scheme.values],
    ['design.schemes.*.description', DESIGN.scheme.values],
    ['design.backgrounds.*.name', DESIGN.background.values],
    ['design.backgrounds.*.description', DESIGN.background.values],
    ['design.cornerOptions.*', DESIGN.corners.values],
    ['design.fontOptions.*', DESIGN.font.values],
    ['design.fontHints.*', DESIGN.font.values],
    ['design.footers.*.name', DESIGN.footer.values],
    ['design.footers.*.description', DESIGN.footer.values],
    ['design.portraitOptions.*.name', DESIGN.portraits.values],
    ['design.portraitOptions.*.description', DESIGN.portraits.values],
];

function jsFiles(dir) {
    return readdirSync(dir).flatMap((name) => {
        const path = join(dir, name);
        return statSync(path).isDirectory() ? (name === 'libs' ? [] : jsFiles(path)) : path.endsWith('.js') ? [path] : [];
    });
}

const text = (lang, key) => key.split('.').reduce((node, part) => node?.[part], lang);

describe('contracts', () => {
    it('namesTheValuesOfTheFile', () => {
        expect(contracts.MENU.MAIN).toBe('MAIN');
        expect(contracts.WORD_KIND.VAGUE_LINKS).toBe('vagueLinks');
        expect(contracts.FIELD_KIND.RICHTEXT).toBe('richtext');
        expect(contracts.AUTOCOMPLETE.GIVEN_NAME).toBe('given-name');
        expect(Object.values(contracts.FIELD_KIND)).toEqual(ENUMS.fieldKind);
    });

    it('everyNameUsedExists', () => {
        const unknown = [];
        for (const file of jsFiles(SRC)) {
            for (const [used, constant, name] of readFileSync(file, 'utf8').matchAll(USE)) {
                if (!(name in contracts[constant])) {
                    unknown.push(`${file.slice(SRC.length + 1)}: ${used}`);
                }
            }
        }
        expect(unknown).toEqual([]);
    });

    it.each([['de', de], ['en', en]])('everyValueHasItsTextIn %s', (language, lang) => {
        const missing = TEXTS.flatMap(([pattern, values]) => values.map(value => pattern.replace('*', value))
            .filter(key => typeof text(lang, key) !== 'string'));
        expect(missing).toEqual([]);
    });
});
