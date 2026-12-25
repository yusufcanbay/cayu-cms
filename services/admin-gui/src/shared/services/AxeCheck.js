import { WCAG_AA } from '../utils/axeProblems.js';

/** axe-core and its German texts, copied next to the admin by the build (rollup.config.mjs). */
const AXE_SCRIPT = '/admin/axe/axe.min.js';
const AXE_LOCALES = { de: '/admin/axe/de.json' };

/** The texts of axe in the language of the admin, fetched once for all pages checked (null: English, axe's own). */
let localeText = null;

/** axe-core in the frame: it measures there, with the stylesheets of the website — loaded once per page shown. */
async function axeIn(doc) {
    const win = doc.defaultView;
    if (win.axe) {
        return win.axe;
    }
    await new Promise((resolve, reject) => {
        const script = doc.createElement('script');
        script.src = AXE_SCRIPT;
        script.onload = resolve;
        script.onerror = () => reject(new Error('axe-core not loaded'));
        doc.head.append(script);
    });
    return win.axe;
}

/**
 * What a rule is about, in the language of the admin. Taken from the locale file, not given to axe.configure: axe makes functions of the texts of
 * its messages (new Function), which the Content-Security-Policy of the admin forbids — rightly; the short text of a rule is plain.
 */
async function helpOf(violation) {
    const locale = AXE_LOCALES[document.documentElement.lang];
    if (!locale) {
        return violation.help;
    }
    localeText ??= fetch(locale).then(response => response.json());
    let texts;
    try {
        texts = await localeText;
    } catch {
        // the finding counts, not its language: said in English, the next check asks for the texts again
        localeText = null;
        return violation.help;
    }
    return texts.rules?.[violation.id]?.help ?? violation.help;
}

/** The findings of WCAG 2.2 AA in the page as it looks now (axe's violations). Running transitions are finished first, so colours are final. */
export async function checkPreview(doc) {
    const axe = await axeIn(doc);
    doc.getAnimations().forEach((animation) => {
        // endless ones (a slideshow) cannot be finished — they stay as they are
        if (animation.effect?.getTiming().iterations !== Infinity) {
            animation.finish();
        }
    });
    const result = await axe.run(doc, { runOnly: { type: 'tag', values: WCAG_AA }, resultTypes: ['violations'] });
    const helps = await Promise.all(result.violations.map(helpOf));
    return result.violations.map((violation, index) => ({ ...violation, help: helps[index] }));
}
