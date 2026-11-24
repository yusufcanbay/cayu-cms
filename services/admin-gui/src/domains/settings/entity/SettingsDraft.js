import { PAGE_TYPE } from '../../../shared/contracts.js';

/** The theme saved with the settings: only one so far (the design page chooses the look). */
const THEME = 'klar';

/** The form of the settings as loaded: copies of the lists, so the draft can change without touching the site. */
export function draftFromSite(site, homePageId) {
    return {
        name: site.name,
        defaultLanguage: site.defaultLanguage,
        languages: [...site.languages],
        easyLanguages: [...site.easyLanguages],
        homePageId: homePageId ?? '',
        searchEngines: site.searchEngines !== false,
    };
}

/**
 * A language ticked or unticked in one of the lists (languages, easyLanguages). A language no longer offered loses its
 * easy language too: there is no easy language of a language the website does not have.
 */
export function withLanguage(draft, list, code, on) {
    const changed = { ...draft };
    if (on) {
        changed[list] = [...new Set([...draft[list], code])];
    } else {
        changed[list] = draft[list].filter(language => language !== code);
    }
    if (list === 'languages' && !on) {
        changed.easyLanguages = draft.easyLanguages.filter(language => language !== code);
    }
    return changed;
}

/** Another default language: it is one of the languages of the website from then on. */
export function withDefaultLanguage(draft, code) {
    return withLanguage({ ...draft, defaultLanguage: code }, 'languages', code, true);
}

/** What goes to the server: the name without spaces around it. */
export function siteToSave(draft) {
    return {
        name: draft.name.trim(),
        defaultLanguage: draft.defaultLanguage,
        languages: draft.languages,
        easyLanguages: draft.easyLanguages,
        searchEngines: draft.searchEngines,
        theme: THEME,
    };
}

/** The pages that can be the start page: no posts. */
export function homePageChoices(pages) {
    return pages.filter(page => page.type === PAGE_TYPE.PAGE);
}
