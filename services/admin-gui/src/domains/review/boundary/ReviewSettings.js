import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openReviewSettings, saveReviewSettings } from '../control/ReviewRequests.js';
import { reviewSwitchToggled } from '../entity/ReviewSettingsSlice.js';

/** The card of the four-eyes principle in the settings (ticket #8, admins only): one switch, saved on its own. */
class ReviewSettings extends BaseElement {
    extractState(state) {
        return state.reviewSettings;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openReviewSettings());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveReviewSettings());
    }

    view() {
        const { loading, draft, saving, message, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-review">
                <h2 class="pf-section__title" id="cayu-settings-review">${get('settings.review.title')}</h2>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-checkbox .label="${get('settings.review.switch')}" .hint="${get('settings.review.hint')}" .checked="${draft.enabled}"
                            @field-change="${(event) => store.dispatch(reviewSwitchToggled(event.detail.value))}"></cayu-checkbox>
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('settings.review.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-review-settings', ReviewSettings);
