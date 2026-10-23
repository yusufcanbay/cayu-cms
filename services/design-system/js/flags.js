// Flags of the languages (flag-icons, MIT — css/flag-icons.css, SVGs in flags/). SVG instead of emoji flags,
// which Windows shows only as two letters.

/** The country whose flag stands for a language (ISO 3166-1 alpha-2, lower case as flag-icons names them). */
export const LANGUAGE_COUNTRY = Object.freeze({
    de: 'de', en: 'gb', tr: 'tr', ar: 'sa', ru: 'ru', pl: 'pl', fr: 'fr', it: 'it',
});

/** CSS classes of the flag of a language; an unknown language gets the neutral flag "xx" of flag-icons. */
export const flagClass = (language) => `fi fi-${LANGUAGE_COUNTRY[language] ?? 'xx'}`;
