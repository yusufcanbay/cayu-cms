import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import store from '../../../store/Store.js';
import { makeSignLanguagePage, openSignLanguage } from '../control/AccessibilityRequests.js';

/**
 * The page in German Sign Language (admins): why it is needed, and the way to make it — CaYu makes the page from its
 * template, the video comes from interpreters; once online it is linked in the header and in the statement. The state
 * lives in the store (entity/AccessibilitySlice.js: signLanguage).
 */
class SignLanguageSection extends BaseElement {
    extractState(state) {
        return state.accessibility.signLanguage;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openSignLanguage());
    }

    /** The page made, with the way to it — or the button that makes it. */
    _state() {
        const { loading, pageId, making } = this.state;
        if (loading) {
            return '';
        }
        if (pageId) {
            return html`
                <p role="status">${get('accessibility.signLanguage.made')}
                    <a href="/admin/pages/${pageId}">${get('accessibility.signLanguage.open')}</a></p>`;
        }
        return html`
            <div class="pf-page__footer-actions">
                <button type="button" class="pf-btn pf-btn--tonal" ?disabled="${making}" @click="${() => store.dispatch(makeSignLanguagePage())}">
                    ${get('accessibility.signLanguage.make')}</button>
            </div>`;
    }

    view() {
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-sign-language-title">
                <h2 class="pf-section__title" id="cayu-sign-language-title">${get('accessibility.signLanguage.title')}</h2>
                <p class="pf-hint">${get('accessibility.signLanguage.intro')}</p>
                <p class="pf-hint">${get('accessibility.signLanguage.online')}</p>
                ${errorBanner(infoText(this.state.error))}
                ${this._state()}
            </section>`;
    }
}

customElements.define('cayu-sign-language', SignLanguageSection);
