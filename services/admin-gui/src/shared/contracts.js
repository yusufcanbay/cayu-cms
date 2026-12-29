import ENUMS from '../../../contracts/enums.json' with { type: 'json' };
import FORMS from '../../../contracts/forms.json' with { type: 'json' };
import LISTS from '../../../contracts/lists.json' with { type: 'json' };
import EDITOR from '../../../contracts/editor.json' with { type: 'json' };

/*
 * Values of core's enums and of forms, from the files both sides share (services/contracts/): compare with MENU.MAIN,
 * PAGE_STATUS.DRAFT, FIELD_KIND.RICHTEXT instead of writing 'MAIN' by hand. core checks its enums against the file
 * (ContractsTest); test/unit/contracts.test.js checks that every name used here exists and every value has its text.
 */

/** ['MAIN', 'FOOTER'] → { MAIN: 'MAIN', FOOTER: 'FOOTER' }; 'vagueLinks' → VAGUE_LINKS, 'given-name' → GIVEN_NAME. */
export function named(values) {
    // a small letter before a capital gets a "_" between, "-" becomes "_": "vagueLinks" → "vague_Links", "given-name" → "given_name"
    const constant = (value) => value.replace(/([a-z])([A-Z])/g, '$1_$2').replace(/-/g, '_').toUpperCase();
    return Object.freeze(Object.fromEntries(values.map(value => [constant(value), value])));
}

export const MENU = named(ENUMS.menu);
export const PAGE_TYPE = named(ENUMS.pageType);
export const PAGE_STATUS = named(ENUMS.pageStatus);
export const EVENT_STATUS = named(ENUMS.eventStatus);
export const PINBOARD_NOTE_STATUS = named(ENUMS.pinboardNoteStatus);
export const REGISTRATION_STATUS = named(ENUMS.registrationStatus);
export const REPEAT_EVERY = named(ENUMS.repeatEvery);
export const ROLE = named(ENUMS.role);
export const AUDIT_ENTITY = named(ENUMS.auditEntity);
export const AUDIT_ACTION = named(ENUMS.auditAction);
export const STATEMENT_STATUS = named(ENUMS.statementStatus);
export const ADDRESS_ORDER = named(ENUMS.addressOrder);
export const WORD_KIND = named(ENUMS.wordKind);
export const FIELD_KIND = named(ENUMS.fieldKind);
export const MEDIA_KIND = named(ENUMS.mediaKind);
export const IMPORT_WARNING = named(ENUMS.importWarning);

export const FIELD_TYPE = named(FORMS.fieldTypes);
export const CONDITION = named(FORMS.conditionTypes);
export const AUTOCOMPLETE = named(FORMS.autocomplete);

export const WEBHOOK_AUTH = named(LISTS.webhookAuth);
export const MAIL_SECURITY = named(LISTS.mailSecurity);
export const BLOCK_SHOW = named(LISTS.blockShow);
/** The parts of the server the admin shows (core: HealthPart), and why one is down (HealthProblem). */
export const HEALTH_PART = named(LISTS.healthParts);
export const HEALTH_PROBLEM = named(LISTS.healthProblems);
/** The languages of the admin itself, each with its lang/<code>.js — the first is the default (core: AdminLanguages). */
export const ADMIN_LANGUAGES = Object.freeze([...LISTS.adminLanguages]);
/** The fields of an address of the website, in their order (core: ContactField). */
export const ADDRESS_FIELDS = Object.freeze([...LISTS.addressFields]);
/** A link to the phone and the mail of the website's main address, by the kind of link they are (core: Urls.SITE_PHONE, SITE_EMAIL). */
export const SITE_LINK = Object.freeze({ phone: LISTS.siteContactLinks[0], email: LISTS.siteContactLinks[1] });
/** Where a component may stand: on a page or in the footer of every page (core: ComponentSchema.place, ticket #45). */
export const COMPONENT_PLACE = named(LISTS.componentPlaces);
/** The pages the footer always links: legal notice and privacy policy (core: FooterJson). */
export const FOOTER_LEGAL = named(LISTS.footerLegal);
/** The choices of the footer's columns: as many as fit (the first), then the numbers (core: FooterColumns). Stored as a number, "auto" by none. */
export const FOOTER_COLUMNS = Object.freeze([...LISTS.footerColumns]);
/** The colours of the footer: light like the page (the first, stored by leaving it out), dark, black (core: FooterTone). */
export const FOOTER_TONES = Object.freeze([...LISTS.footerTones]);
/** First segments of addresses that are sections of the website, no pages (core: SitePaths.SECTIONS). */
export const SITE_SECTIONS = Object.freeze([...LISTS.siteSections]);

/** Endings of the fields beside an image whose section can be chosen: <image>CropX, …CropY, …CropZoom (core: ImageCrops.Crop). */
export const CROP_FIELD = named(EDITOR.cropFields);
/** What edit.site('…') marks in the theme: the logo and the name of the website. */
export const SITE_PART = named(EDITOR.siteParts);
/** Texts of the page itself the theme marks with edit.pageField('…'). */
export const PAGE_FIELD = named(EDITOR.pageFields);
