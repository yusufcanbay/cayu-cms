const EASY_SUFFIX = '-x-easy';

/** Language views of the site in display order, e.g. ["de", "de-x-easy", "en"]. */
export function siteViews(site) {
    const views = [];
    for (const language of site?.languages ?? ['de']) {
        views.push(language);
        if ((site?.easyLanguages ?? []).includes(language)) {
            views.push(easyView(language));
        }
    }
    return views;
}

/**
 * Views of a page to show and edit: those switched on for the site, in their order. Texts of a language switched off
 * stay stored (switched on again, they are back) — only a page with nothing else shows them.
 */
export function pageViews(page, site) {
    const shown = siteViews(site).filter(view => page.translations?.[view]);
    return shown.length ? shown : Object.keys(page.translations ?? {});
}

/** The easy language view of a language: "de" → "de-x-easy". */
export const easyView = (language) => language + EASY_SUFFIX;
export const isEasy = (view) => view.endsWith(EASY_SUFFIX);
export const baseLanguage = (view) => isEasy(view) ? view.slice(0, -EASY_SUFFIX.length) : view;

/** Title of a page in the default language, else in the first view it has. */
export function pageTitle(page, defaultLanguage) {
    const translations = page?.translations ?? {};
    return translations[defaultLanguage]?.title ?? Object.values(translations)[0]?.title ?? '';
}

/** Public address of a page in the default language (home page → "/"), or null. */
export function publicPath(page, defaultLanguage, homePageId) {
    if (page.id === homePageId) {
        return '/';
    }
    const slug = page.translations?.[defaultLanguage]?.slug;
    if (!slug) {
        return null;
    }
    return page.type === 'POST' ? `/blog/${slug}/` : `/${slug}/`;
}

/** Name of a language in that language, e.g. "de" → "Deutsch", "fr" → "Français" (from the browser, no texts needed). */
export function languageName(code) {
    try {
        const name = new Intl.DisplayNames([code], { type: 'language' }).of(code) ?? code;
        return name.charAt(0).toLocaleUpperCase(code) + name.slice(1);
    } catch {
        return code;
    }
}

/** A text given per language ({ de: …, en: … }) in the language of the admin — else German, else the first there is. */
export function inAdminLanguage(texts) {
    return texts?.[document.documentElement.lang] ?? texts?.de ?? Object.values(texts ?? {})[0] ?? '';
}
