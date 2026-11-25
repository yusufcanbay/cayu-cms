import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/WebhookAuthField.js';
import { applyDelivery, openDelivery, renewDeliverySecret, tryDelivery } from '../control/DeliveryRequests.js';
import { DELIVERY_KINDS, deliveryChanged } from '../entity/Delivery.js';
import { deliveryDraftChanged, deliveryKindChosen, deliverySecretCopied } from '../entity/FormDeliverySlice.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';

/**
 * <cayu-form-delivery .formId="…">: where the answers of a form go — by mail to the recipient, or as JSON to an
 * endpoint (webhook), signed with a key the receiver checks — and signed in if the endpoint wants it. If the endpoint does not answer, the answers are mailed to
 * the recipient with a note — nothing gets lost. Saved on its own, apart from the form; the draft is in the store (formDelivery).
 */
class FormDelivery extends BaseElement {
    extractState(state) {
        return state.formDelivery;
    }

    set formId(id) {
        this._formId = id;
        if (this.isConnected) {
            store.dispatch(openDelivery(id));
        }
    }

    connectedCallback() {
        super.connectedCallback();
        if (this._formId) {
            store.dispatch(openDelivery(this._formId));
        }
    }

    _choose(kind) {
        store.dispatch(deliveryKindChosen(kind));
        // back to mail: applies at once — there is nothing to type
        if (kind === 'mail' && this.state.saved?.webhookUrl) {
            store.dispatch(applyDelivery());
        }
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(applyDelivery());
    }

    _change(key, value) {
        store.dispatch(deliveryDraftChanged({ key, value }));
    }

    async _copy() {
        await navigator.clipboard?.writeText(this.state.saved.secret);
        store.dispatch(deliverySecretCopied());
    }

    view() {
        const { loading, saved, draft, busy, message, error } = this.state;
        if (loading || !saved) {
            return errorBanner(infoText(error));
        }
        const { kind, url, auth } = draft;
        const changed = deliveryChanged(draft, saved);
        return html`
            <fieldset class="cayu-form-delivery">
                <legend class="pf-label">${get('forms.delivery.title')}</legend>
                <div class="pf-chip-set">
                    ${DELIVERY_KINDS.map(option => html`
                        <label class="pf-chip cayu-form-delivery__kind ${kind === option ? 'pf-chip--selected' : ''}">
                            <input class="pf-visually-hidden" type="radio" name="cayu-form-delivery" .value="${option}"
                                .checked="${kind === option}" @change="${() => this._choose(option)}">
                            ${get(`forms.delivery.kinds.${option}`)}
                        </label>`)}
                </div>
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${kind === 'webhook' ? html`
                    <form class="cayu-form-delivery__webhook" @submit="${(event) => this._save(event)}">
                        <div class="pf-label">
                            <label for="cayu-fd-url">${get('forms.delivery.url')}</label>
                            <input id="cayu-fd-url" class="pf-input" type="url" required maxlength="1000" autocomplete="off"
                                aria-describedby="cayu-fd-url-hint" placeholder="https://"
                                .value="${url}" @input="${(event) => this._change('url', event.target.value)}">
                            <span class="pf-hint pf-hint--small" id="cayu-fd-url-hint">${get(saved.allowsPrivate ? 'forms.delivery.urlHintPrivate' : 'forms.delivery.urlHint')}</span>
                        </div>
                        <cayu-webhook-auth .key="${'fd'}" .value="${auth}" @auth-change="${(event) => this._change('auth', event.detail)}"></cayu-webhook-auth>
                        <p class="pf-hint pf-hint--small">${get('forms.delivery.fallback')}</p>
                        <div class="cayu-form-delivery__actions">
                            <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy || (!changed && saved.webhookUrl)}">
                                ${get('forms.delivery.apply')}</button>
                            ${saved.webhookUrl && !changed ? html`
                                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${busy}" @click="${() => store.dispatch(tryDelivery())}">
                                    ${get(busy ? 'forms.delivery.testing' : 'forms.delivery.test')}</button>` : ''}
                        </div>
                    </form>
                    ${saved.secret ? html`
                        <div class="pf-label">
                            <label for="cayu-fd-secret">${get('forms.delivery.secret')}</label>
                            <input id="cayu-fd-secret" class="pf-input cayu-form-delivery__secret" readonly .value="${saved.secret}"
                                aria-describedby="cayu-fd-secret-hint">
                            <span class="pf-hint pf-hint--small" id="cayu-fd-secret-hint">${get('forms.delivery.secretHint')}</span>
                            <div class="cayu-form-delivery__actions">
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => this._copy()}">${get('forms.delivery.copy')}</button>
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small" ?disabled="${busy}" @click="${() => store.dispatch(renewDeliverySecret())}">
                                    ${get('forms.delivery.renew')}</button>
                            </div>
                        </div>
                        <p class="pf-hint pf-hint--small">${get('forms.delivery.privacy')}</p>` : ''}` : ''}
            </fieldset>`;
    }
}

customElements.define('cayu-form-delivery', FormDelivery);
