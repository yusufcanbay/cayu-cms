import { html, nothing, render } from '../../libs/lit-html.js';
import { get } from '../../App.js';
import { WEBHOOK_AUTH } from '../contracts.js';

const KINDS = Object.values(WEBHOOK_AUTH);

/**
 * <cayu-webhook-auth .value="${auth}" .key="${'fd'}" @auth-change="…">: how CaYu signs in at an endpoint — none, a token,
 * an API key in a header of the endpoint's choice, or user and password. The secret is only typed, never shown: once
 * saved ({@code secretSet}), an empty field keeps it. Fires "auth-change" with {kind, headerName, username, secret, secretSet}.
 */
class WebhookAuthField extends HTMLElement {
    constructor() {
        super();
        this._value = { kind: WEBHOOK_AUTH.NONE, headerName: '', username: '', secret: '', secretSet: false };
        this._key = 'auth';
    }

    set value(value) {
        this._value = { kind: WEBHOOK_AUTH.NONE, headerName: '', username: '', secret: '', secretSet: false, ...value };
        this._draw();
    }

    set key(key) {
        this._key = key;
        this._draw();
    }

    connectedCallback() {
        this._draw();
    }

    _change(field, value) {
        this._value = { ...this._value, [field]: value };
        if (field === 'kind' && value === WEBHOOK_AUTH.HEADER && !this._value.headerName) {
            this._value.headerName = 'X-API-Key';
        }
        this._draw();
        this.dispatchEvent(new CustomEvent('auth-change', { detail: this._value }));
    }

    _draw() {
        const { kind, headerName, username, secret, secretSet } = this._value;
        const id = `cayu-wa-${this._key}`;
        render(html`
            <div class="cayu-webhook-auth">
                <div class="pf-label">
                    <label for="${id}-kind">${get('forms.auth.label')}</label>
                    <select id="${id}-kind" class="pf-input pf-input--select" aria-describedby="${id}-kind-hint"
                        @change="${(event) => this._change('kind', event.target.value)}">
                        ${KINDS.map(option => html`<option value="${option}" ?selected="${option === kind}">${get(`forms.auth.kinds.${option}`)}</option>`)}
                    </select>
                    <span class="pf-hint pf-hint--small" id="${id}-kind-hint">${get(`forms.auth.hints.${kind}`)}</span>
                </div>
                ${kind === WEBHOOK_AUTH.HEADER ? html`
                    <div class="pf-label">
                        <label for="${id}-header">${get('forms.auth.headerName')}</label>
                        <input id="${id}-header" class="pf-input" required maxlength="60" pattern="[A-Za-z0-9\\-]+" autocomplete="off"
                            .value="${headerName}" @input="${(event) => this._change('headerName', event.target.value)}">
                    </div>` : ''}
                ${kind === WEBHOOK_AUTH.BASIC ? html`
                    <div class="pf-label">
                        <label for="${id}-user">${get('forms.auth.username')}</label>
                        <input id="${id}-user" class="pf-input" required maxlength="200" autocomplete="off"
                            .value="${username}" @input="${(event) => this._change('username', event.target.value)}">
                    </div>` : ''}
                ${kind !== WEBHOOK_AUTH.NONE ? html`
                    <div class="pf-label">
                        <label for="${id}-secret">${get(`forms.auth.secrets.${kind}`)}</label>
                        <input id="${id}-secret" class="pf-input" type="password" maxlength="2000" autocomplete="new-password"
                            ?required="${!secretSet}" aria-describedby="${id}-secret-hint"
                            .value="${secret ?? ''}" @input="${(event) => this._change('secret', event.target.value)}">
                        <span class="pf-hint pf-hint--small" id="${id}-secret-hint">${get(secretSet ? 'forms.auth.secretKept' : 'forms.auth.secretSealed')}</span>
                    </div>` : nothing}
            </div>`, this);
    }
}

customElements.define('cayu-webhook-auth', WebhookAuthField);

/** What goes to the server: the secret only when typed (empty keeps the saved one). */
export const authBody = (auth) => auth && auth.kind !== WEBHOOK_AUTH.NONE
    ? { kind: auth.kind, headerName: auth.headerName || null, username: auth.username || null, secret: auth.secret || null }
    : { kind: WEBHOOK_AUTH.NONE };
