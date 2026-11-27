import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { askAiStatus, checkSite, ignoreWord } from '../control/AccessibilityRequests.js';
import { hintHref, withHints } from '../entity/AccessibilityModel.js';
import { aiCheckDialog } from './AiCheckDialog.js';
import { describeHint, hintList, viewName } from './HintList.js';
import { isAdmin } from '../../../shared/session.js';
import './StatementSection.js';
import './SignLanguageSection.js';
import './AiSettingsSection.js';
import './WordsSection.js';

/**
 * Accessibility of the whole website: the pages whose content has hints, each hint with the way to its place in the
 * editor. Checked when opened (and again on request) — the server looks at every page as the website shows it. The
 * state lives in the store (entity/AccessibilitySlice.js), each card reads its own part.
 */
class AccessibilityPage extends BaseElement {
    extractState(state) {
        return state.accessibility;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(checkSite());
        store.dispatch(askAiStatus());
    }

    /** The AI's view of one page — on request only; "Show" opens the editor at that place. */
    async _checkWithAi(page) {
        const result = await aiCheckDialog({ pageId: page.pageId, views: [page.view], status: this.state.ai });
        if (result?.blockId) {
            location.assign(hintHref(page.pageId, result.view, result.blockId));
        }
    }

    /** The word is not reported on this website any more: the pages are checked again, the own words shown anew. */
    _ignore(hint, view) {
        store.dispatch(ignoreWord({ hint, view }));
    }

    /** All good, or how many hints on how many pages and the pages with them. */
    _hints() {
        const { checking, pages, error } = this.state;
        if (checking) {
            return spinner();
        }
        const found = withHints(pages);
        if (found.pages.length === 0) {
            if (error) {
                return '';
            }
            return html`<p class="pf-banner pf-banner--success" role="status">${get('accessibility.allGood')}</p>`;
        }
        return html`
            <p class="cayu-hints__summary" role="status">${summaryText(found.pages.length, found.hints)}</p>
            ${found.pages.map(page => this._page(page))}`;
    }

    view() {
        const { checking, pages, ai, message, error } = this.state;
        const again = html`<button type="button" class="pf-btn pf-btn--tonal" ?disabled="${checking}"
            @click="${() => store.dispatch(checkSite())}">${get('accessibility.check')}</button>`;
        return html`
            <div class="pf-page">
                ${pageHeader(get('accessibility.title'), get('accessibility.subtitle'), again)}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${this._hints()}
                ${ai.enabled && !checking && pages.length ? this._aiPages(pages) : ''}
                ${isAdmin() ? html`<cayu-accessibility-words></cayu-accessibility-words>
                    <cayu-statement></cayu-statement><cayu-sign-language></cayu-sign-language><cayu-ai-settings></cayu-ai-settings>` : ''}
            </div>`;
    }

    /** Every page in every view, each to be checked by the AI on request. */
    _aiPages(pages) {
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-ai-pages-title">
                <h2 class="pf-section__title" id="cayu-ai-pages-title">${get('accessibility.ai.pagesTitle')}</h2>
                <p class="pf-hint">${get('accessibility.ai.pagesIntro', { provider: get(`accessibility.ai.providers.${this.state.ai.provider}`) })}</p>
                <ul class="cayu-hints">
                    ${pages.map(page => html`
                        <li class="cayu-hints__item">
                            <p class="cayu-hints__title">${page.title} <span class="cayu-hints__view-tag">${viewName(page.view)}</span></p>
                            <button type="button" class="pf-btn pf-btn--text cayu-hints__show"
                                aria-label="${get('accessibility.ai.checkPage', { title: page.title, view: viewName(page.view) })}"
                                @click="${() => this._checkWithAi(page)}">${get('accessibility.ai.check')}</button>
                        </li>`)}
                </ul>
            </section>`;
    }

    _page(page) {
        const headingId = `cayu-hints-${page.pageId}-${page.view}`;
        // the address in the heading: two pages may share a title, their sections still need different names
        return html`
            <section class="pf-card pf-section" aria-labelledby="${headingId}">
                <h2 class="pf-section__title" id="${headingId}">${page.title} <span class="cayu-hints__view-tag">${viewName(page.view)} · ${pagePath(page.slug)}</span></h2>
                ${hintList(page.hints, hint => html`
                    <a class="pf-btn pf-btn--text cayu-hints__show" href="${hintHref(page.pageId, page.view, hint.blockId)}"
                        aria-label="${get('accessibility.show')}: ${describeHint(hint).title}">${get('accessibility.show')}</a>`,
                    hint => this._ignore(hint, page.view))}
            </section>`;
    }
}

customElements.define('cayu-accessibility-page', AccessibilityPage);

/** Address of a page as people see it: "/kontakt/", the home page "/". */
function pagePath(slug) {
    return slug ? `/${slug}/` : '/';
}

/** German and English need the singular for one page and one hint ("1 Seite mit 1 Hinweis"); several hints always mean "Hinweisen". */
function summaryText(pages, hints) {
    if (hints === 1) {
        return get('accessibility.summaryOne');
    }
    if (pages === 1) {
        return get('accessibility.summaryOnePage', { hints });
    }
    return get('accessibility.summary', { pages, hints });
}
