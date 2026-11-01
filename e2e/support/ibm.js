/*
 * Second opinion: IBM Equal Access engine (Apache 2.0), ruleset WCAG 2.2 (A and AA), run in the page — the engine is a
 * local file, no rules are fetched. Only definite violations count (not "potential", "recommendation", "manual").
 * Needs a context with bypassCSP (the website allows no injected script).
 */
import { createRequire } from 'node:module';

const ENGINE = createRequire(import.meta.url).resolve('accessibility-checker-engine/ace.js');

/**
 * Where the engine cannot judge, with the reason — each only for its rule and only inside its part of the page:
 * text over a photo: the engine compares with the page behind the photo, not with the photo and the scrim of the
 * theme (62 % of the black scrim: the light text keeps about 5.4:1 even over a white photo, more than the 4.5:1
 * needed — see .cayu-hero--cover::before).
 */
const CANNOT_JUDGE = [
    { rule: 'text_contrast_sufficient', inside: '.cayu-hero--cover' },
];

/** Violations of the page; ignored: { ruleId: 'why' } — rules judged not to apply here, with the reason. */
export async function ibmViolations(page, { ignored = {} } = {}) {
    if (!(await page.evaluate(() => typeof window.ace !== 'undefined'))) {
        await page.addScriptTag({ path: ENGINE });
    }
    const results = await page.evaluate(async (cannotJudge) => {
        const report = await new window.ace.Checker().check(document, ['WCAG_2_2']);
        const inside = (path, selector) => {
            const element = document.evaluate(path, document, null, XPathResult.FIRST_ORDERED_NODE_TYPE, null).singleNodeValue;
            return element instanceof Element && element.closest(selector) !== null;
        };
        return report.results
            .filter(result => result.value[0] === 'VIOLATION' && result.value[1] === 'FAIL')
            .filter(result => !cannotJudge.some(known => known.rule === result.ruleId && inside(result.path.dom, known.inside)))
            .map(result => ({ rule: result.ruleId, message: result.message, place: result.path.dom }));
    }, CANNOT_JUDGE);
    const failed = new Map();
    // the website in an editor or preview frame is checked as the website itself (its own test), not as part of the admin
    const own = results.filter(found => !found.place.includes('/iframe['));
    for (const result of own.filter(found => !ignored[found.rule])) {
        const entry = failed.get(result.rule) ?? { message: result.message, places: [] };
        entry.places.push(result.place);
        failed.set(result.rule, entry);
    }
    return [...failed].map(([rule, { message, places }]) => `${rule}: ${message} — ${places.slice(0, 5).join(' | ')}`);
}
