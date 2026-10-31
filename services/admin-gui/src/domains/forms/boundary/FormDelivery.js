import { html, nothing, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { authBody } from '../../../shared/components/WebhookAuthField.js';
import { loadDelivery, newDeliverySecret, saveDelivery, testDelivery } from '../control/FormControl.js';

/**
 * <cayu-form-delivery .formId="…">: where the answers of a form go — by mail to the recipient, or as JSON to an
 * endpoint (webhook), signed with a key the receiver checks — and signed in if the endpoint wants it. If the endpoint does not answer, the answers are mailed to
 * the recipient with a note — nothing gets lost. Saved on its own, apart from the form.
 */
class FormDelivery extends HTMLElement {
    constructor() {
        super();
        this._state = { loading: true, saved: null, kind: 'mail', url: '', auth: null, busy: false, message: null, error: null };
    }

    set formId(id) {
        this._formId = id;
        if (this.isConnected) {
            this._load();
        }
    }

    connectedCallback() {
        this._draw();
        if (this._formId) {
            this._load();
        }
    }

    async _load() {
        try {
            const saved = await loadDelivery(this._formId);
            this._set({ loading: false, saved, kind: saved.webhookUrl ? 'webhook' : 'mail', url: saved.webhookUrl ?? '', auth: this._auth(saved) });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    /** The sign-in as saved — the secret field empty (it is never shown). */
    _auth(saved) {
        return { ...saved.auth, secret: '' };
    }

    _set(changes) {
        Object.assign(this._state, changes);
        this._draw();
    }

    _errorText(err) {
        const code = errorCode(err);
        const status = err?.response?.data?.details?.status;
        const text = code ? get(`errors.${code}`, { status }) : '';
        return text && !text.startsWith('[') ? text : get('errors.generic');
    }

    async _run(action, done) {
        this._set({ busy: true, message: null, error: null });
        try {
            const result = await action();
            this._set({ busy: false, ...done(result) });
        } catch (err) {
            this._set({ busy: false, error: this._errorText(err) });
        }
    }

    _save(e) {
        e?.preventDefault();
        const webhookUrl = this._state.kind === 'webhook' ? this._state.url.trim() : null;
        const auth = authBody(this._state.auth);
        return this._run(() => saveDelivery(this._formId, { webhookUrl, auth }), (saved) => ({ saved, url: saved.webhookUrl ?? '',
            auth: this._auth(saved),
            message: get(saved.webhookUrl ? 'forms.delivery.savedWebhook' : 'forms.delivery.savedMail') }));
    }

    _choose(kind) {
        this._set({ kind, message: null, error: null });
        // back to mail: applies at once — there is nothing to type
        if (kind === 'mail' && this._state.saved?.webhookUrl) {
            this._save();
        }
    }

    _test() {
        return this._run(() => testDelivery(this._formId), (result) => ({ message: get('forms.delivery.tested', { status: result.status }) }));
    }

    _renew() {
        return this._run(() => newDeliverySecret(this._formId), (saved) => ({ saved, message: get('forms.delivery.renewed') }));
    }

    async _copy() {
        await navigator.clipboard?.writeText(this._state.saved.secret);
        this._set({ message: get('forms.delivery.copied') });
    }

    _draw() {
        const { loading, saved, kind, url, auth, busy, message, error } = this._state;
        if (loading || !saved) {
            render(error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : nothing, this);
            return;
        }
        const changed = kind === 'webhook' && (url.trim() !== (saved.webhookUrl ?? '')
            || JSON.stringify(authBody(auth)) !== JSON.stringify(authBody(this._auth(saved))));
        render(html`
            <fieldset class="cayu-form-delivery">
                <legend class="pf-label">${get('forms.delivery.title')}</legend>
                <div class="pf-chip-set">
                    ${['mail', 'webhook'].map(option => html`
                        <label class="pf-chip cayu-form-delivery__kind ${kind === option ? 'pf-chip--selected' : ''}">
                            <input class="pf-visually-hidden" type="radio" name="cayu-form-delivery" .value="${option}"
                                .checked="${kind === option}" @change="${() => this._choose(option)}">
                            ${get(`forms.delivery.kinds.${option}`)}
                        </label>`)}
                </div>
                <cayu-notice .message="${message}"></cayu-notice>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${kind === 'webhook' ? html`
                    <form class="cayu-form-delivery__webhook" @submit="${(e) => this._save(e)}">
                        <div class="pf-label">
                            <label for="cayu-fd-url">${get('forms.delivery.url')}</label>
                            <input id="cayu-fd-url" class="pf-input" type="url" required maxlength="1000" autocomplete="off"
                                aria-describedby="cayu-fd-url-hint" placeholder="https://"
                                .value="${url}" @input="${(e) => this._set({ url: e.target.value })}">
                            <span class="pf-hint pf-hint--small" id="cayu-fd-url-hint">${get(saved.allowsPrivate ? 'forms.delivery.urlHintPrivate' : 'forms.delivery.urlHint')}</span>
                        </div>
                        <cayu-webhook-auth .key="${'fd'}" .value="${auth}" @auth-change="${(e) => this._set({ auth: e.detail })}"></cayu-webhook-auth>
                        <p class="pf-hint pf-hint--small">${get('forms.delivery.fallback')}</p>
                        <div class="cayu-form-delivery__actions">
                            <button type="submit" class="pf-btn pf-btn--filled pf-btn--small" ?disabled="${busy || (!changed && saved.webhookUrl)}">
                                ${get('forms.delivery.apply')}</button>
                            ${saved.webhookUrl && !changed ? html`
                                <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${busy}" @click="${() => this._test()}">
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
                                <button type="button" class="pf-btn pf-btn--text pf-btn--small" ?disabled="${busy}" @click="${() => this._renew()}">
                                    ${get('forms.delivery.renew')}</button>
                            </div>
                        </div>
                        <p class="pf-hint pf-hint--small">${get('forms.delivery.privacy')}</p>` : ''}` : ''}
            </fieldset>`, this);
    }
}

customElements.define('cayu-form-delivery', FormDelivery);
