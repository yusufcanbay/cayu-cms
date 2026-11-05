import ENUMS from '../../../contracts/enums.json' with { type: 'json' };

/*
 * Values of core's enums, from the file both sides share (services/contracts/enums.json): compare with MENU.MAIN,
 * PAGE_STATUS.DRAFT, FIELD_KIND.RICHTEXT instead of writing 'MAIN' by hand. core checks its enums against the file
 * (ContractsTest); test/unit/contracts.test.js checks that every name used here exists and every value has its text.
 */

/** ['MAIN', 'FOOTER'] → { MAIN: 'MAIN', FOOTER: 'FOOTER' }; 'vagueLinks' → VAGUE_LINKS, 'richtext' → RICHTEXT. */
export function named(values) {
    return Object.freeze(Object.fromEntries(values.map(value => [value.replace(/([a-z])([A-Z])/g, '$1_$2').toUpperCase(), value])));
}

export const MENU = named(ENUMS.menu);
export const PAGE_TYPE = named(ENUMS.pageType);
export const PAGE_STATUS = named(ENUMS.pageStatus);
export const ROLE = named(ENUMS.role);
export const STATEMENT_STATUS = named(ENUMS.statementStatus);
export const ADDRESS_ORDER = named(ENUMS.addressOrder);
export const WORD_KIND = named(ENUMS.wordKind);
export const FIELD_KIND = named(ENUMS.fieldKind);
export const MEDIA_KIND = named(ENUMS.mediaKind);
