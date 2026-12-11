/*
 * Accessibility check of a page with axe-core: WCAG 2.2 AA (includes 2.1 AA = BITV 2.0), or the rules named. Each finding as one line —
 * rule, impact, what it means and where (the first five places) — so a failed test says at once what is wrong.
 */
import AxeBuilder from '@axe-core/playwright';

export const WCAG_AA = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];


/**
 * @param rules only these rules instead of all of WCAG 2.2 AA
 * @param minPasses guard: at least this many checks passed — an empty result must not come from an empty page
 */
export async function violations(page, { rules = null, minPasses = 0 } = {}) {
    // colours are measured as they end up: a button just enabled may still be fading (once seen in Firefox)
    await finishTransitions(page);
    const builder = new AxeBuilder({ page });
    const checked = rules ? builder.withRules(rules) : builder.withTags(WCAG_AA);
    const result = await checked.analyze();
    if (result.passes.length < minPasses) {
        throw new Error(`axe-core checked only ${result.passes.length} rules — was the page empty?`);
    }
    return result.violations.map(describe);
}

/** Ends running CSS transitions and animations — in the page and in the editor's frame (one level deep). */
async function finishTransitions(page) {
    for (const frame of page.frames()) {
        await frame.evaluate(() => document.getAnimations().forEach(animation => {
            // endless ones (a slideshow) cannot be finished — they stay as they are
            if (animation.effect?.getTiming().iterations !== Infinity) {
                animation.finish();
            }
        })).catch(() => {});
    }
}

function describe(violation) {
    const places = violation.nodes.map(node => node.target.join(' ')).slice(0, 5).join(' | ');
    return `${violation.id} (${violation.impact}): ${violation.help} — ${places}`;
}
