import { registerTranslateConfig, use, get, listenForLangChanged } from './libs/lit-translate.js';
import de from './lang/de.js';
import en from './lang/en.js';
import { ADMIN_LANGUAGES } from './shared/contracts.js';

/** One text file per language of the admin (contracts/lists.json adminLanguages — contracts.test.js checks both match). */
export const UI_LANGUAGES = { de, en };
/** The language of the admin when none is chosen, or one it does not have. */
const DEFAULT_LANGUAGE = ADMIN_LANGUAGES[0];
const STORAGE_KEY = 'cayu-admin-lang';

registerTranslateConfig({
    loader: (lang) => Promise.resolve(UI_LANGUAGES[lang] ?? UI_LANGUAGES[DEFAULT_LANGUAGE])
});

const savedLang = localStorage.getItem(STORAGE_KEY) ?? DEFAULT_LANGUAGE;
use(savedLang).then(() => { document.documentElement.lang = savedLang; });

/** Switches the language of the admin itself (not of the website). */
export const useLanguage = (lang) => {
    localStorage.setItem(STORAGE_KEY, lang);
    document.documentElement.lang = lang;
    return use(lang);
};

export { get, listenForLangChanged };

import './AdminRoot.js';
