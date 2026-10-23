import { registerTranslateConfig, use, get, listenForLangChanged } from './libs/lit-translate.js';
import de from './lang/de.js';
import en from './lang/en.js';

export const UI_LANGUAGES = { de, en };
const STORAGE_KEY = 'cayu-admin-lang';

registerTranslateConfig({
    loader: (lang) => Promise.resolve(UI_LANGUAGES[lang] ?? UI_LANGUAGES.de)
});

const savedLang = localStorage.getItem(STORAGE_KEY) ?? 'de';
use(savedLang).then(() => { document.documentElement.lang = savedLang; });

/** Switches the language of the admin itself (not of the website). */
export const useLanguage = (lang) => {
    localStorage.setItem(STORAGE_KEY, lang);
    document.documentElement.lang = lang;
    return use(lang);
};

export { get, listenForLangChanged };

import './AdminRoot.js';
