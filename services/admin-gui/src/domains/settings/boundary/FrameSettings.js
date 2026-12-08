import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openFrameSettings, saveFrameSettings } from '../control/FrameRequests.js';
import { frameSwitchToggled } from '../entity/FrameSettingsSlice.js';

/** The card of the frame for other programs under the same domain (e.g. a shop) in the settings, admins only: one switch, off by default. */
class FrameSettings extends BaseElement {
    extractState(state) {
        return state.frameSettings;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openFrameSettings());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveFrameSettings());
    }

    view() {
        const { loading, draft, saving, message, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-frame">
                <h2 class="pf-section__title" id="cayu-settings-frame">${get('settings.frame.title')}</h2>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-checkbox .label="${get('settings.frame.switch')}" .hint="${get('settings.frame.hint')}" .checked="${draft.enabled}"
                            @field-change="${(event) => store.dispatch(frameSwitchToggled(event.detail.value))}"></cayu-checkbox>
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('settings.frame.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-frame-settings', FrameSettings);
