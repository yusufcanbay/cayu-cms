import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { loadCustomCss } from '../../design/control/CustomCssRequests.js';
import { problemView } from '../../design/boundary/CssCheckResult.js';
import { pagePath, viewName } from './HintList.js';
import { checkAllPages } from '../control/CssSiteCheck.js';
import { CSS_SITE_CHECK, problemCount } from '../entity/CssSiteCheckSlice.js';

/**
 * The own CSS (ticket #20) on the accessibility page, admins only and only while it is switched on: the server's check reads the HTML and sees no CSS,
 * so every page is checked here in the browser with axe-core, with and without the CSS — on request, it takes about a second per page. The pages
 * are those the page lists (state.accessibility.pages); they load in a frame nobody sees.
 */
class CustomCssCheck extends BaseElement {
    extractState(state) {
        return { ...state.cssSiteCheck, customCss: state.customCss.saved, pages: state.accessibility.pages, checking: state.accessibility.checking };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(loadCustomCss());
    }

    _start() {
        checkAllPages(this.querySelector('.cayu-css-site-check__frame'), this.state.pages);
    }

    _result() {
        const { state, done, total, results } = this.state;
        if (state === CSS_SITE_CHECK.RUNNING) {
            return html`<p class="pf-hint" role="status">${get('accessibility.css.running', { done, total })}</p>`;
        }
        if (state === CSS_SITE_CHECK.FAILED) {
            return html`<p class="pf-banner pf-banner--warning" role="status">${get('accessibility.css.failed')}</p>`;
        }
        if (state !== CSS_SITE_CHECK.DONE) {
            return '';
        }
        if (results.length === 0) {
            return html`<p class="pf-banner pf-banner--success" role="status">${get('accessibility.css.none', { total })}</p>`;
        }
        return html`
            <p class="pf-banner pf-banner--warning" role="status">${get('accessibility.css.found', { count: problemCount(results), pages: results.length })}</p>
            ${results.map(page => html`
                <h3 class="cayu-css-site-check__page">${page.title} <span class="cayu-hints__view-tag">${viewName(page.view)} · ${pagePath(page.slug)}</span></h3>
                <ul class="cayu-css-check__list">${page.problems.map(problemView)}</ul>`)}`;
    }

    view() {
        const { customCss, state, pages, checking } = this.state;
        if (!customCss?.active) {
            return '';
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-css-site-check-title">
                <h2 class="pf-section__title" id="cayu-css-site-check-title">${get('accessibility.css.title')}</h2>
                <p class="pf-hint">${get('accessibility.css.intro')}</p>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--tonal" ?disabled="${state === CSS_SITE_CHECK.RUNNING || checking || pages.length === 0}"
                        @click="${() => this._start()}">${get('accessibility.css.check')}</button>
                    <a class="pf-btn pf-btn--text" href="/admin/design/css">${get('accessibility.css.edit')}</a>
                </div>
                ${this._result()}
                <p class="pf-hint">${get('design.css.check.notWhat')}</p>
                <iframe class="cayu-css-site-check__frame" title="${get('accessibility.css.frame')}" aria-hidden="true" tabindex="-1"></iframe>
            </section>`;
    }
}

customElements.define('cayu-custom-css-check', CustomCssCheck);
