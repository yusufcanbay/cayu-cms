/*
 * The texts of the admin in the language of the user guide, from its own language file (services/admin-gui/src/lang): the walk-through finds
 * the buttons by them, and the guide may only name buttons that exist.
 */

/** The language of the guide and of the admin in its pictures: de or en. */
export const LANGUAGE = process.env.HANDBOOK_LANGUAGE;

const texts = (await import(`../../services/admin-gui/src/lang/${LANGUAGE}.js`)).default;

/** The text of a key, e.g. "auth.setupCode"; a key that is gone ends the script. */
export function text(key, values = {}) {
    const found = key.split('.').reduce((part, name) => part?.[name], texts);
    if (typeof found !== 'string') {
        throw new Error(`no text "${key}" in ${LANGUAGE}.js`);
    }
    return Object.entries(values).reduce((filled, [name, value]) => filled.replaceAll(`{{${name}}}`, value), found);
}

/** The text up to its first placeholder: "Your website is online — {{count}} pages" → "Your website is online — ". */
export const beginning = (key) => text(key).split('{{')[0].trim();

function everyText(part) {
    return typeof part === 'string' ? [part] : Object.values(part).flatMap(everyText);
}

/** Every text of the admin, to look up the names the guide quotes. */
export const allTexts = () => everyText(texts);
