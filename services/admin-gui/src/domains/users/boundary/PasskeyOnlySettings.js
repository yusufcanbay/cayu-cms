import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openPasskeyOnly, savePasskeyOnly } from '../control/PasskeyOnlyRequests.js';
import { passkeyOnlyToggled } from '../entity/PasskeyOnlySlice.js';

/**
 * The card "sign in only with a passkey" on the people page (admins only): one switch, saved on its own after confirming again. Switching on is
 * refused while someone has no passkey: the error names them.
 */
class PasskeyOnlySettings extends BaseElement {
    extractState(state) {
        return state.passkeyOnly;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openPasskeyOnly());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(savePasskeyOnly());
    }

    view() {
        const { loading, draft, saving, message, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-users-passkey-only">
                <h2 class="pf-section__title" id="cayu-users-passkey-only">${get('users.passkeyOnly.title')}</h2>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-checkbox .label="${get('users.passkeyOnly.switch')}" .hint="${get('users.passkeyOnly.hint')}" .checked="${draft.enabled}"
                            @field-change="${(event) => store.dispatch(passkeyOnlyToggled(event.detail.value))}"></cayu-checkbox>
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('users.passkeyOnly.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-passkey-only-settings', PasskeyOnlySettings);
