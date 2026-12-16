import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuInput.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { checkOidc, openOidc, resetOidc, saveOidc } from '../control/OidcSettingsRequests.js';
import { oidcSourceKey } from '../entity/OidcDraft.js';
import { oidcDraftChanged, oidcSecretTyped } from '../entity/OidcSettingsSlice.js';

/**
 * The card "sign in with a login" on the people page (admins only, OIDC #33): the provider of a school, a city or a company people already sign in
 * with. The address to enter at the provider is shown to copy. Given by the installation (CAYU_OIDC_*), it is only shown. The secret is never shown:
 * left empty, the saved one stays. The state lives in the store (entity/OidcSettingsSlice.js).
 */
class OidcSettings extends BaseElement {
    extractState(state) {
        return state.oidcSettings;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openOidc());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveOidc());
    }

    /** Only with the fields filled in as the browser checks them. */
    _check() {
        if (!this.querySelector('form').reportValidity()) {
            return;
        }
        store.dispatch(checkOidc());
    }

    /** A field of the provider: its text keys by its name, typed into the draft. */
    _field(name, type, extra = {}) {
        return html`
            <cayu-input control-id="cayu-oidc-${name}" type="${type}" autocomplete="off" required .maxlength="${extra.maxlength}"
                .label="${get(`users.oidc.fields.${name}`)}" .hint="${get(`users.oidc.hints.${name}`)}" .value="${this.state.draft[name] ?? ''}"
                .readonly="${extra.readOnly}" @field-change="${(event) => store.dispatch(oidcDraftChanged({ [name]: event.detail.value }))}"></cayu-input>`;
    }

    view() {
        const { loading, saved, draft, secret, busy, message, error } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-users-oidc">${get('users.oidc.title')}</h2>`;
        if (loading || !draft) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-users-oidc">${title}${errorBanner(infoText(error))}</section>`;
        }
        const readOnly = saved.source === 'installation';
        let secretHint = 'users.oidc.hints.secret';
        if (saved.hasSecret) {
            secretHint = 'users.oidc.hints.secretSaved';
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-users-oidc">
                ${title}
                <p class="pf-hint">${get('users.oidc.intro')}</p>
                <p class="pf-hint">${get(oidcSourceKey(saved.source))}</p>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                <cayu-input control-id="cayu-oidc-redirect" type="text" .readonly="${true}" .label="${get('users.oidc.fields.redirectUri')}"
                    .hint="${get('users.oidc.hints.redirectUri')}" .value="${saved.redirectUri}"></cayu-input>
                <form class="cayu-oidc-settings__form" aria-labelledby="cayu-users-oidc" @submit="${(event) => this._save(event)}">
                    ${this._field('name', 'text', { maxlength: 60, readOnly })}
                    ${this._field('issuer', 'url', { maxlength: 255, readOnly })}
                    ${this._field('clientId', 'text', { maxlength: 255, readOnly })}
                    ${readOnly ? nothing : html`
                        <cayu-input control-id="cayu-oidc-secret" type="password" autocomplete="new-password" maxlength="500"
                            .label="${get('users.oidc.fields.secret')}" .hint="${get(secretHint)}" .value="${secret}"
                            @field-change="${(event) => store.dispatch(oidcSecretTyped(event.detail.value))}"></cayu-input>
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('common.save')}</button>
                            <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._check()}">
                                ${get('users.oidc.check')}
                            </button>
                            ${saved.source === 'admin' ? html`<button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}"
                                @click="${() => store.dispatch(resetOidc())}">${get('users.oidc.reset')}</button>` : nothing}
                        </div>`}
                </form>
            </section>`;
    }
}

customElements.define('cayu-oidc-settings', OidcSettings);
