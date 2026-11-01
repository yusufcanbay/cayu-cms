/*
 * Second opinion: Siteimprove Alfa (MIT) — checks the page after the W3C ACT rules for WCAG 2.2 A and AA, locally
 * (only the rule engine, nothing is uploaded). Each failure as one line: rule, where (the first five places).
 */
import { Audit, Outcome } from '@siteimprove/alfa-act';
import { Playwright } from '@siteimprove/alfa-playwright';
import rules from '@siteimprove/alfa-rules';
import { Refinement } from '@siteimprove/alfa-refinement';
import { Conformance, Criterion } from '@siteimprove/alfa-wcag';

const AA = rules.filter(rule => rule.hasRequirement(Refinement.and(Criterion.isCriterion, Conformance.isAA())));

/**
 * Failed ACT rules of the page; ignored: { 'sia-r…': 'why' } — rules judged not to apply here, with the reason.
 * minPasses guards against an empty result from a page that was not there.
 */
export async function alfaFailures(page, { ignored = {}, minPasses = 20 } = {}) {
    const document = await page.evaluateHandle(() => window.document);
    const alfaPage = await Playwright.toPage(document);
    const outcomes = [...await Audit.of(alfaPage, AA).evaluate()];
    const passed = outcomes.filter(outcome => Outcome.isPassed(outcome)).length;
    if (passed < minPasses) {
        throw new Error(`Alfa passed only ${passed} checks — was the page empty?`);
    }
    const failed = new Map();
    for (const outcome of outcomes) {
        if (!Outcome.isFailed(outcome)) {
            continue;
        }
        const rule = outcome.rule.uri.split('/').pop();
        if (ignored[rule]) {
            continue;
        }
        const places = failed.get(rule) ?? [];
        places.push(placeOf(outcome.target));
        failed.set(rule, places);
    }
    return [...failed].map(([rule, places]) => `${rule}: ${places.slice(0, 5).join(' | ')}`);
}

function placeOf(target) {
    if (typeof target?.path === 'function') {
        return target.path().toString();
    }
    return String(target).slice(0, 120);
}
