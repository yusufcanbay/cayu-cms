import { ADDRESS_ORDER } from '../../../shared/contracts.js';

/** A copy to edit, so typing changes nothing before it is saved. */
export function copyCountry(country) {
    return { ...country, phone: { ...country.phone } };
}

/**
 * Another country: what CaYu suggests for it — or empty fields where it has nothing to suggest; the main time zone of
 * the country all the same, or the one chosen until now. noSuggestion: whether the fields are empty for that reason.
 */
export function chosenCountry(choices, draft, code) {
    const choice = choices.find(candidate => candidate.code === code);
    if (choice?.suggestion) {
        return { draft: copyCountry(choice.suggestion), noSuggestion: false };
    }
    const timeZone = choice?.timeZones?.[0] ?? draft.timeZone;
    return { draft: { code, phone: { countryCode: '', trunkPrefix: '' }, addressOrder: ADDRESS_ORDER.POSTAL_CODE_FIRST, timeZone }, noSuggestion: true };
}

/** What goes to the server: the phone parts without spaces around them. */
export function typedCountry(draft) {
    return { ...draft, phone: { countryCode: draft.phone.countryCode.trim(), trunkPrefix: draft.phone.trunkPrefix.trim() } };
}

/** The time zones of the country itself (first in the list, marked there). */
export function zonesOfCountry(choices, code) {
    return choices.find(candidate => candidate.code === code)?.timeZones ?? [];
}

/** The languages of the website, the default one first — one example of a date for each. */
export function siteLanguages(site) {
    return [site.defaultLanguage, ...site.languages.filter(language => language !== site.defaultLanguage)];
}
