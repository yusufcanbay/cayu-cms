import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openSignInWays, saveSignInWays } from '../control/SignInWaysRequests.js';
import { showsOidcSwitch, signInWayToggled } from '../entity/SignInWaysSlice.js';

/**
 * The card "ways to sign in" on the people page (admins only): a passkey always works; password + code and the login (only while one is set up) are
 * switches, freely combined, saved together after confirming again. Switching a way off is refused while someone would have no way in left: the
 * error names them.
 */
class SignInWaysSettings extends BaseElement {
    extractState(state) {
        return { ...state.signInWays, oidcShown: showsOidcSwitch(state.oidcSettings) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openSignInWays());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveSignInWays());
    }

    _switch(way) {
        return html`<cayu-checkbox .label="${get(`users.signInWays.${way}`)}" .hint="${get(`users.signInWays.${way}Hint`)}" .checked="${this.state.draft[way]}"
            @field-change="${(event) => store.dispatch(signInWayToggled({ way, allowed: event.detail.value }))}"></cayu-checkbox>`;
    }

    view() {
        const { loading, draft, saving, message, error, oidcShown } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-users-sign-in-ways">
                <h2 class="pf-section__title" id="cayu-users-sign-in-ways">${get('users.signInWays.title')}</h2>
                <p>${get('users.signInWays.intro')}</p>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-checkbox .label="${get('users.signInWays.passkey')}" .hint="${get('users.signInWays.passkeyHint')}" .checked="${true}"
                            .disabled="${true}"></cayu-checkbox>
                        ${this._switch('password')}
                        ${oidcShown ? this._switch('oidc') : ''}
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('users.signInWays.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-sign-in-ways-settings', SignInWaysSettings);
