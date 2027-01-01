import { readdirSync, readFileSync, statSync } from 'node:fs';
import { join, relative } from 'node:path';
import { describe, expect, it } from 'vitest';
import * as contracts from '../../src/shared/contracts.js';
import ENUMS from '../../../contracts/enums.json' with { type: 'json' };
import FORMS from '../../../contracts/forms.json' with { type: 'json' };
import LISTS from '../../../contracts/lists.json' with { type: 'json' };
import EDITOR from '../../../contracts/editor.json' with { type: 'json' };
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
const CONSTANTS = Object.keys(contracts).filter(name => name !== 'named' && name !== 'SITE_SECTIONS' && name !== 'ADMIN_LANGUAGES' && name !== 'FOOTER_COLUMNS');
// a constant with one of its names: "MENU.MAIN" ✓, "FIELD_KIND.RICHTEXT" ✓, "MENU.main" ✗, "menu.MAIN" ✗
const USE = new RegExp(`\\b(${CONSTANTS.join('|')})\\.([A-Z][A-Z0-9_]*)\\b`, 'g');

/** Where the admin shows a text per value ("*" = the value) and the values. */
const TEXTS = [
    ['audit.actions.*', ENUMS.auditAction],
    ['audit.types.*', ENUMS.auditEntity],
    ['editor.versions.reason.*', ENUMS.revisionReason],
    ['users.roles.*', ENUMS.role],
    ['events.status.*', ENUMS.eventStatus],
    ['registrations.status.*', ENUMS.registrationStatus],
    ['pinboard.status.*', ENUMS.pinboardNoteStatus],
    ['events.repeatEvery.*', ENUMS.repeatEvery],
    ['pages.type.*', ENUMS.pageType],
    ['menu.*', ENUMS.menu],
    ['menu.*Hint', ENUMS.menu],
    ['accessibility.statement.statuses.*', ENUMS.statementStatus],
    ['settings.country.addressOrders.*', ENUMS.addressOrder],
    ['accessibility.words.*', ENUMS.wordKind],
    // a map is made from the address, not chosen
    ['media.pick.*', ENUMS.mediaKind.filter(kind => kind !== contracts.MEDIA_KIND.MAP)],
    ['media.drop.hints.*', ENUMS.mediaKind.filter(kind => kind !== contracts.MEDIA_KIND.MAP)],
    ['import.warning.*', ENUMS.importWarning],
    ['forms.types.*', FORMS.fieldTypes],
    ['forms.builder.conditionTypes.*', FORMS.conditionTypes],
    ['forms.builder.conditionShort.*', FORMS.conditionTypes],
    ['forms.autocompleteOptions.*', FORMS.autocomplete],
    ['forms.auth.kinds.*', LISTS.webhookAuth],
    ['forms.auth.hints.*', LISTS.webhookAuth],
    // without signing in there is no secret
    ['forms.auth.secrets.*', LISTS.webhookAuth.filter(kind => kind !== contracts.WEBHOOK_AUTH.NONE)],
    ['settings.mail.security.*', LISTS.mailSecurity],
    ['editor.showIn.*', LISTS.blockShow],
    ['editor.footer.columnOptions.*', LISTS.footerColumns],
    ['account.kinds.*', LISTS.passkeyKinds],
    ['editor.pageField.*', EDITOR.pageFields],
    ['settings.health.parts.*', LISTS.healthParts],
    ['settings.health.problems.*', LISTS.healthProblems],
    ['design.nav.*', DESIGN.nav.values],
    ['design.navHint.*', DESIGN.nav.values],
    ['design.schemes.*.name', DESIGN.scheme.values],
    ['design.schemes.*.description', DESIGN.scheme.values],
    ['design.backgrounds.*.name', DESIGN.background.values],
    ['design.backgrounds.*.description', DESIGN.background.values],
    ['design.cornerOptions.*', DESIGN.corners.values],
    ['design.fontOptions.*', DESIGN.font.values],
    ['design.fontHints.*', DESIGN.font.values],
    ['design.headerTones.*.name', DESIGN.headerTone.values],
    ['design.headerTones.*.description', DESIGN.headerTone.values],
    ['design.portraitOptions.*.name', DESIGN.portraits.values],
    ['design.portraitOptions.*.description', DESIGN.portraits.values],
    ['design.widths.*.name', DESIGN.width.values],
    ['design.widths.*.description', DESIGN.width.values],
];

function jsFiles(dir) {
    return readdirSync(dir).flatMap((name) => {
        const path = join(dir, name);
        return statSync(path).isDirectory() ? (name === 'libs' ? [] : jsFiles(path)) : path.endsWith('.js') ? [path] : [];
    });
}

const JAVA_FORMS = join(import.meta.dirname, '../../../core/src/main/java/de/cayu/cms/core/form/control');
/** Details the builder never causes (it makes ids, types and options itself, limits the length of plain texts, offers pages and purposes from lists) — shown with the general text. */
const TECHNICAL_DETAILS = ['definition', 'step', 'stepId', 'field', 'fieldId', 'fieldType', 'optionValue', 'autocomplete', 'consentPageId',
    'title', 'submitLabel', 'successMessage', 'linkLabel'];

/** Every detail FormDefinition may send with "form.invalid": its invalid("…") and the names of the texts it checks. */
function formDetails() {
    const source = readFileSync(join(JAVA_FORMS, 'FormDefinition.java'), 'utf8');
    // the names of FormJson: public static final String CONDITION = "condition"; → CONDITION: condition
    const constants = Object.fromEntries([...readFileSync(join(JAVA_FORMS, 'FormJson.java'), 'utf8')
        .matchAll(/static final String (\w+) = "([^"]*)";/g)].map(([, name, value]) => [name, value]));
    // the same in FormDefinition itself (INVALID_LINK = "link")
    Object.assign(constants, Object.fromEntries([...source.matchAll(/static final String (\w+) = "([^"]*)";/g)].map(([, name, value]) => [name, value])));
    const details = new Set();
    // invalid("stepId") ✓, invalid(FormJson.FIELDS) ✓, invalid(INVALID_LINK) ✓, invalid(name) ✗ (a text below)
    for (const [, literal, constant] of source.matchAll(/invalid\((?:"(\w+)"|(?:FormJson\.)?([A-Z_]+))\)/g)) {
        details.add(literal ?? constants[constant]);
    }
    // the texts it checks by name: putTexts(result, FormJson.TITLE, …) ✓, putRichTexts(result, FormJson.HINT, …) ✓
    for (const [, constant] of source.matchAll(/put(?:Rich)?Texts\(\w+, FormJson\.([A-Z_]+),/g)) {
        details.add(constants[constant]);
    }
    return [...details].sort();
}

/** The files that work inside the preview of the website (the iframe of the editor): all of boundary/frame/, and its styles. */
const frameFiles = () => [...sources(join(SRC, 'domains/editor/boundary/frame'), '.js').map(path => relative(SRC, path)), 'css/editor-frame.css'];

function sources(dir, ending) {
    return readdirSync(dir).flatMap((name) => {
        const path = join(dir, name);
        return statSync(path).isDirectory() ? (name === 'libs' ? [] : sources(path, ending)) : path.endsWith(ending) ? [path] : [];
    });
}

/** The marks the admin reads: [data-cayu-menu-entry] and element.dataset.cayuMenuEntry → menu-entry. */
function usedMarks() {
    const marks = new Set();
    for (const file of [...sources(SRC, '.js'), ...sources(SRC, '.css')]) {
        const source = readFileSync(file, 'utf8');
        // data-cayu-page-field ✓ → page-field; data-cayu ✗ (nothing after it)
        for (const [, mark] of source.matchAll(/data-cayu-([a-z][a-z-]*[a-z])/g)) {
            marks.add(mark);
        }
        // dataset.cayuPageField ✓ → page-field; dataset.cayu ✗
        for (const [, mark] of source.matchAll(/dataset\.cayu([A-Z][A-Za-z]*)/g)) {
            marks.add(mark.replace(/[A-Z]/g, (letter, index) => (index ? '-' : '') + letter.toLowerCase()));
        }
    }
    return marks;
}

/** Classes the admin makes itself (classList.add/toggle, className = …, class="…" in its templates) — not the theme's. */
function adminClasses() {
    const classes = new Set();
    for (const file of sources(SRC, '.js')) {
        const source = readFileSync(file, 'utf8');
        // classList.add('cayu-edit-entry', 'cayu-x') ✓, classList.toggle('cayu-edit-draft', draft) ✓, classList.remove(…) ✗ (only takes away)
        for (const [, args] of source.matchAll(/classList\.(?:add|toggle)\(([^)]*)\)/g)) {
            args.match(/cayu-[a-zA-Z0-9_-]+/g)?.forEach(name => classes.add(name));
        }
        // className = 'cayu-menu-label cayu-editable' ✓, class="pf-btn cayu-edit-add" ✓
        for (const [, list] of source.matchAll(/class(?:Name)?\s*=\s*["'`]([^"'`]*)["'`]/g)) {
            list.match(/cayu-[a-zA-Z0-9_-]+/g)?.forEach(name => classes.add(name));
        }
    }
    return classes;
}

/** Classes of <body> from the design (cayu-nav-side …), set by core from design-choices.json. */
const BODY_CLASSES = Object.values(DESIGN).filter(choice => choice.class).flatMap(choice => choice.values.map(value => choice.class + value));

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

    it('findsTheDetailsOfForms', () => {
        const details = formDetails();
        expect(details).toContain('fieldLabel');
        expect(details).toContain('link');
        expect(details).toContain('hint');
        expect(details).not.toContain(undefined);
    });

    it.each([['de', de], ['en', en]])('everyDetailOfAFormPeopleCanCauseHasItsTextIn %s', (language, lang) => {
        const missing = formDetails().filter(detail => !TECHNICAL_DETAILS.includes(detail))
            .filter(detail => typeof lang.forms.invalidDetail[detail] !== 'string');
        expect(missing).toEqual([]);
    });

    it('theEditorReadsOnlyTheMarksCoreWrites', () => {
        const unknown = [...usedMarks()].filter(mark => !EDITOR.marks.includes(mark));
        expect(unknown).toEqual([]);
    });

    it('theEditorLooksOnlyForClassesTheThemeHas', () => {
        const own = adminClasses();
        const unknown = new Set();
        for (const file of frameFiles()) {
            // a class in a selector: '.cayu-nav__list > [data-cayu-menu-entry]' ✓ → cayu-nav__list, 'cayu-x' without a dot ✗
            for (const [, name] of readFileSync(join(SRC, file), 'utf8').matchAll(/\.(cayu-[a-zA-Z0-9_-]*[a-zA-Z0-9])/g)) {
                if (!own.has(name) && !EDITOR.themeClasses.includes(name) && !BODY_CLASSES.includes(name)) {
                    unknown.add(`${file}: ${name}`);
                }
            }
        }
        expect([...unknown]).toEqual([]);
    });

    it.each([['de', de], ['en', en]])('everyValueHasItsTextIn %s', (language, lang) => {
        const missing = TEXTS.flatMap(([pattern, values]) => values.map(value => pattern.replace('*', value))
            .filter(key => typeof text(lang, key) !== 'string'));
        expect(missing).toEqual([]);
    });
});

describe('languages of the admin', () => {
    it('has a text file and an import in App.js for each language of the list, and no other', () => {
        const files = readdirSync(join(SRC, 'lang')).filter(name => name.endsWith('.js')).map(name => name.slice(0, -'.js'.length));
        expect(files.sort()).toEqual([...LISTS.adminLanguages].sort());
        const app = readFileSync(join(SRC, 'App.js'), 'utf8');
        for (const language of LISTS.adminLanguages) {
            expect(app, `App.js imports lang/${language}.js`).toContain(`import ${language} from './lang/${language}.js'`);
        }
    });
});
