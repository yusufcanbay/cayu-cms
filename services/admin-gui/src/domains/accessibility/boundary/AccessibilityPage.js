import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { describeHint, hintHref, hintWord, ignoreHintWord, loadSiteHints } from '../control/AccessibilityControl.js';
import { loadAiStatus } from '../control/AiControl.js';
import { aiCheckDialog } from './AiCheckDialog.js';
import { hintList, viewName } from './HintList.js';
import { isAdmin } from '../../../shared/session.js';
import './StatementSection.js';
import './SignLanguageSection.js';
import './AiSettingsSection.js';
import './WordsSection.js';

/**
 * Accessibility of the whole website: the pages whose content has hints, each hint with the way to its place in the
 * editor. Checked when opened (and again on request) — the server looks at every page as the website shows it.
 */
class AccessibilityPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, pages: [], ai: { enabled: false }, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
        loadAiStatus().then(ai => this._set({ ai }));
    }

    /** The AI's view of one page — on request only; "Show" opens the editor at that place. */
    async _checkWithAi(page) {
        const result = await aiCheckDialog({ pageId: page.pageId, views: [page.view], status: this.state.ai });
        if (result?.blockId) {
            location.assign(hintHref(page.pageId, result.view, result.blockId));
        }
    }

    /** The word is not reported on this website any more: the pages are checked again, the own words shown anew. */
    async _ignore(hint, view) {
        try {
            await ignoreHintWord(hint, view);
            this._set({ message: get('accessibility.wordIgnored', { word: hintWord(hint) }) });
            this.querySelector('cayu-accessibility-words')?.reload();
            await this._load();
        } catch (err) {
            this._set({ error: errorText(err) });
        }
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
        const { loading, pages, ai, message, error } = this.state;
        const withHints = pages.filter(page => page.hints.length > 0);
        const count = withHints.reduce((sum, page) => sum + page.hints.length, 0);
        const again = html`<button type="button" class="pf-btn pf-btn--tonal" ?disabled="${loading}"
            @click="${() => this._load()}">${get('accessibility.check')}</button>`;
        return html`
            <div class="pf-page">
                ${pageHeader(get('accessibility.title'), get('accessibility.subtitle'), again)}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                ${loading ? spinner() : ''}
                ${!loading && !error && withHints.length === 0 ? html`
                    <p class="pf-banner pf-banner--success" role="status">${get('accessibility.allGood')}</p>` : ''}
                ${!loading && withHints.length > 0 ? html`
                    <p class="cayu-hints__summary" role="status">${summaryText(withHints.length, count)}</p>
                    ${withHints.map(page => this._page(page))}` : ''}
                ${ai.enabled && !loading && pages.length ? this._aiPages(pages) : ''}
                ${isAdmin() ? html`<cayu-accessibility-words @cayu-words-saved="${() => this._load()}"></cayu-accessibility-words>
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
        return html`
            <section class="pf-card pf-section" aria-labelledby="${headingId}">
                <h2 class="pf-section__title" id="${headingId}">${page.title} <span class="cayu-hints__view-tag">${viewName(page.view)}</span></h2>
                ${hintList(page.hints, hint => html`
                    <a class="pf-btn pf-btn--text cayu-hints__show" href="${hintHref(page.pageId, page.view, hint.blockId)}"
                        aria-label="${get('accessibility.show')}: ${describeHint(hint).title}">${get('accessibility.show')}</a>`,
                    hint => this._ignore(hint, page.view))}
            </section>`;
    }
}

customElements.define('cayu-accessibility-page', AccessibilityPage);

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
