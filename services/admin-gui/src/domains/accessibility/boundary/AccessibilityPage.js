import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { describeHint, hintHref, loadSiteHints } from '../control/AccessibilityControl.js';
import { hintList, viewName } from './HintList.js';
import { isAdmin } from '../../../shared/session.js';
import './StatementSection.js';
import './SignLanguageSection.js';

/**
 * Accessibility of the whole website: the pages whose content has hints, each hint with the way to its place in the
 * editor. Checked when opened (and again on request) — the server looks at every page as the website shows it.
 */
class AccessibilityPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, pages: [], error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        this._set({ loading: true, error: null });
        try {
            const pages = await loadSiteHints();
            this._set({ loading: false, pages });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    view() {
        const { loading, pages, error } = this.state;
        const withHints = pages.filter(page => page.hints.length > 0);
        const count = withHints.reduce((sum, page) => sum + page.hints.length, 0);
        const again = html`<button type="button" class="pf-btn pf-btn--tonal" ?disabled="${loading}"
            @click="${() => this._load()}">${get('accessibility.check')}</button>`;
        return html`
            <div class="pf-page">
                ${pageHeader(get('accessibility.title'), get('accessibility.subtitle'), again)}
                ${errorBanner(error)}
                ${loading ? spinner() : ''}
                ${!loading && !error && withHints.length === 0 ? html`
                    <p class="pf-banner pf-banner--success" role="status">${get('accessibility.allGood')}</p>` : ''}
                ${!loading && withHints.length > 0 ? html`
                    <p class="cayu-hints__summary" role="status">${get('accessibility.summary', { pages: withHints.length, hints: count })}</p>
                    ${withHints.map(page => this._page(page))}` : ''}
                ${isAdmin() ? html`<cayu-statement></cayu-statement><cayu-sign-language></cayu-sign-language>` : ''}
            </div>`;
    }

    _page(page) {
        const headingId = `cayu-hints-${page.pageId}-${page.view}`;
        return html`
            <section class="pf-card pf-section" aria-labelledby="${headingId}">
                <h2 class="pf-section__title" id="${headingId}">${page.title} <span class="cayu-hints__view-tag">${viewName(page.view)}</span></h2>
                ${hintList(page.hints, hint => html`
                    <a class="pf-btn pf-btn--text cayu-hints__show" href="${hintHref(page.pageId, page.view, hint.blockId)}"
                        aria-label="${get('accessibility.show')}: ${describeHint(hint).title}">${get('accessibility.show')}</a>`)}
            </section>`;
    }
}

customElements.define('cayu-accessibility-page', AccessibilityPage);
