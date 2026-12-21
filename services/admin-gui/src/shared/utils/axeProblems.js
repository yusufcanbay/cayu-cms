/**
 * The accessibility check of own CSS (ticket #20), pure: what axe-core finds with the CSS and not without it — on the page of the own CSS (the preview)
 * and on the accessibility page (every page). The website without own CSS is checked by the tests of CaYu, so only what the CSS adds is the person's.
 */

/** The rules of WCAG 2.2 AA (includes 2.1 AA = BITV 2.0), as in the E2E tests (e2e/support/axe.js). */
export const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

/** One place of one finding: the rule and where ("rule|selector"). */
const placeKey = (rule, node) => `${rule}|${node.target.join(' ')}`;

/** The contrast axe measured at a place of the rule color-contrast, else null: { ratio, expected }. */
function contrastOf(node) {
    const data = node.any?.find(check => check.data?.contrastRatio)?.data;
    if (!data) {
        return null;
    }
    return { ratio: data.contrastRatio, expected: Number.parseFloat(data.expectedContrastRatio) };
}

/**
 * The places axe finds with the CSS (after) that it did not find without (before), each once: { rule, help, target, contrast }. The order of
 * axe (by rule) stays.
 */
export function newProblems(before, after) {
    const known = new Set(before.flatMap(violation => violation.nodes.map(node => placeKey(violation.id, node))));
    return after.flatMap(violation => violation.nodes
        .filter(node => !known.has(placeKey(violation.id, node)))
        .map(node => ({ rule: violation.id, help: violation.help, target: node.target.join(' '), contrast: contrastOf(node) })));
}
