import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { loadSignLanguage, makeSignLanguage } from '../control/AccessibilityControl.js';

/**
 * The page in German Sign Language (admins): why it is needed, and the way to make it — CaYu makes the page from its
 * template, the video comes from interpreters; once online it is linked in the header and in the statement.
 */
class SignLanguageSection extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, pageId: null, making: false, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        loadSignLanguage()
            .then(({ pageId }) => this._set({ loading: false, pageId }))
            .catch(() => this._set({ loading: false, error: get('errors.load') }));
    }

    async _make() {
        this._set({ making: true, error: null });
        try {
            const { pageId } = await makeSignLanguage();
            this._set({ making: false, pageId });
        } catch (err) {
            this._set({ making: false, error: errorText(err) });
        }
    }

    view() {
        const { loading, pageId, making, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-sign-language-title">
                <h2 class="pf-section__title" id="cayu-sign-language-title">${get('accessibility.signLanguage.title')}</h2>
                <p class="pf-hint">${get('accessibility.signLanguage.intro')}</p>
                <p class="pf-hint">${get('accessibility.signLanguage.online')}</p>
                ${errorBanner(error)}
                ${loading ? '' : pageId ? html`
                    <p role="status">${get('accessibility.signLanguage.made')}
                        <a href="/admin/pages/${pageId}">${get('accessibility.signLanguage.open')}</a></p>` : html`
                    <div class="pf-page__footer-actions">
                        <button type="button" class="pf-btn pf-btn--tonal" ?disabled="${making}" @click="${() => this._make()}">
                            ${get('accessibility.signLanguage.make')}</button>
                    </div>`}
            </section>`;
    }
}

customElements.define('cayu-sign-language', SignLanguageSection);
