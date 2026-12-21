import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { CHECK } from '../entity/CustomCssSlice.js';

/** Contrast as people read it: one decimal, in the language of the admin ("2,8"). */
const ratio = (value) => new Intl.NumberFormat(document.documentElement.lang || 'de', { maximumFractionDigits: 1 }).format(value);

/** One place the CSS makes worse: what axe says, where, and for contrast the numbers (also the accessibility page, every page). */
export function problemView(problem) {
    const contrast = problem.contrast
        ? html` ${get('design.css.check.contrast', { ratio: ratio(problem.contrast.ratio), expected: ratio(problem.contrast.expected) })}`
        : '';
    return html`<li>${problem.help}${contrast} <code class="cayu-css-check__where">${problem.target}</code></li>`;
}

/**
 * The accessibility check of the preview with own CSS (ticket #20): what it found that the CSS adds, and what it does not check — that is for the
 * person to check. Read out when it changes (aria-live), as the check runs after „Vorschau aktualisieren“.
 */
export function cssCheckView(check) {
    let result = '';
    if (check.state === CHECK.RUNNING) {
        result = html`<p class="pf-hint">${get('design.css.check.running')}</p>`;
    } else if (check.state === CHECK.FAILED) {
        result = html`<p class="pf-banner pf-banner--warning">${get('design.css.check.failed')}</p>`;
    } else if (check.state === CHECK.DONE && check.problems.length === 0) {
        result = html`<p class="pf-banner pf-banner--success">${get('design.css.check.none')}</p>`;
    } else if (check.state === CHECK.DONE) {
        result = html`
            <p class="pf-banner pf-banner--warning">${get('design.css.check.found', { count: check.problems.length })}</p>
            <ul class="cayu-css-check__list">${check.problems.map(problemView)}</ul>`;
    }
    return html`
        <section class="cayu-css-check" aria-labelledby="cayu-css-check-title">
            <h2 class="pf-section__title" id="cayu-css-check-title">${get('design.css.check.title')}</h2>
            <div aria-live="polite">${result}</div>
            <p class="pf-hint">${get('design.css.check.what')} <a href="/admin/accessibility">${get('design.css.check.allPages')}</a></p>
            <p class="pf-hint">${get('design.css.check.notWhat')}</p>
        </section>`;
}
