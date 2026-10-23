import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { loadInvite, registerPasskey, setup, signIn } from '../control/AuthControl.js';
import { passkeyError } from './PasskeyErrors.js';

/**
 * Sign-in with a passkey. While nobody exists yet: setup of the first admin with the code from the server log.
 */
class LoginPage extends BaseElement {
    constructor() {
        super();
        this.setupRequired = false;
        this.state = { busy: false, error: null };
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _signIn() {
        this._set({ busy: true, error: null });
        try {
            await signIn();
            location.reload();
        } catch (err) {
            this._set({ busy: false, error: passkeyError(err) });
        }
    }

    async _setup(e) {
        e.preventDefault();
        const form = e.target;
        this._set({ busy: true, error: null });
        try {
            const { inviteToken } = await setup(form.elements.code.value, form.elements.name.value);
            await registerPasskey(inviteToken, await loadInvite(inviteToken));
            location.assign('/admin/pages');
        } catch (err) {
            this._set({ busy: false, error: passkeyError(err) });
        }
    }

    view() {
        const { busy, error } = this.state;
        return html`
            <main class="cayu-auth">
                <div class="pf-card cayu-auth__card">
                    <span class="pf-nav__logo">${icon('world', 24)}</span>
                    ${this.setupRequired ? html`
                        <h1 class="pf-page__title">${get('auth.setupTitle')}</h1>
                        <p class="pf-page__subtitle">${get('auth.setupText')}</p>
                        ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                        <form class="cayu-auth__form" @submit="${(e) => this._setup(e)}">
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-setup-code">${get('auth.setupCode')}</label>
                                <span class="pf-field__hint" id="cayu-setup-code-hint">${get('auth.setupCodeHint')}</span>
                                <input class="pf-input" id="cayu-setup-code" name="code" required autocomplete="off"
                                    aria-describedby="cayu-setup-code-hint">
                            </div>
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-setup-name">${get('auth.yourName')}</label>
                                <input class="pf-input" id="cayu-setup-name" name="name" required maxlength="100" autocomplete="name">
                            </div>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('auth.createPasskey')}</button>
                        </form>
                        <p class="pf-field__hint">${get('auth.haveAPasskey')}</p>
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._signIn()}">
                            ${icon('key')} ${get('auth.signIn')}
                        </button>
                    ` : html`
                        <h1 class="pf-page__title">${get('auth.title')}</h1>
                        <p class="pf-page__subtitle">${get('auth.text')}</p>
                        ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                        <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._signIn()}">
                            ${icon('key')} ${get('auth.signIn')}
                        </button>
                        <p class="pf-field__hint">${get('auth.noPasskey')}</p>
                    `}
                </div>
            </main>
        `;
    }
}

customElements.define('cayu-login-page', LoginPage);
