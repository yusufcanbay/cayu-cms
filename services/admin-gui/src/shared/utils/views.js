const EASY_SUFFIX = '-x-easy';

/** Language views of the site in display order, e.g. ["de", "de-x-easy", "en"]. */
export function siteViews(site) {
    const views = [];
    for (const language of site?.languages ?? ['de']) {
        views.push(language);
        if ((site?.easyLanguages ?? []).includes(language)) {
            views.push(language + EASY_SUFFIX);
        }
    }
    return views;
}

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
