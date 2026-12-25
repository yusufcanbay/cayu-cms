import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { OIDC_SIGN_IN, setup, signIn, signInWithPassword } from '../control/AuthControl.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { passkeyError } from './PasskeyErrors.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { oidcName, passwordOffered } from '../../../shared/session.js';

/** Longest setup code as typed, with spaces or dashes (core: SetupDto.MAX_CODE). */
const SETUP_CODE_MAX = 40;

/**
 * Sign-in with a passkey, or with login name + password + app code (for those without a passkey). While nobody exists yet: setup of the
 * first admin with the code from the server log — then the invitation page, where the admin chooses passkey or password.
 */
class LoginPage extends BaseElement {
    constructor() {
        super();
        this.setupRequired = false;
        this.state = { busy: false, error: this._cameBackRefused(), password: false };
    }

    /** Back from the login of the provider without getting in (not connected, refused): said once, then gone from the address. */
    _cameBackRefused() {
        const params = new URLSearchParams(location.search);
        if (params.get('signIn') !== 'failed') {
            return null;
        }
        history.replaceState(null, '', location.pathname);
        return get('auth.oidcFailed', { name: oidcName() });
    }

    /** "Sign in with <login>" — only where one is set up; a link: the browser goes to the provider and comes back signed in. */
    _oidcChoice() {
        const name = oidcName();
        if (!name) {
            return '';
        }
        return html`
            <a class="pf-btn pf-btn--outlined" href="${OIDC_SIGN_IN}">
                ${icon('world')} ${get('auth.oidcSignIn', { name })}
            </a>`;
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

    async _setup(event) {
        event.preventDefault();
        const form = event.target;
        this._set({ busy: true, error: null });
        try {
            const { inviteToken } = await setup(form.elements.code.value, form.elements.name.value);
            location.assign(`/admin/invite#${inviteToken}`);
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'auth.failed') });
        }
    }

    async _signInWithPassword(event) {
        event.preventDefault();
        const form = event.target;
        this._set({ busy: true, error: null });
        try {
            await signInWithPassword({ loginName: form.elements.loginName.value.trim(), password: form.elements.password.value,
                code: form.elements.code.value.trim() });
            location.reload();
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'auth.failed') });
        }
    }

    _passwordForm(busy) {
        return html`
            <form class="cayu-auth__form" @submit="${(event) => this._signInWithPassword(event)}">
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-sign-in-name">${get('password.loginName')}</label>
                    <input class="pf-input" id="cayu-sign-in-name" name="loginName" required maxlength="50"
                        autocomplete="username" autocapitalize="none" spellcheck="false">
                </div>
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-sign-in-password">${get('password.password')}</label>
                    <input class="pf-input" id="cayu-sign-in-password" name="password" type="password" required maxlength="200"
                        autocomplete="current-password">
                </div>
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-sign-in-code">${get('password.code')}</label>
                    <span class="pf-hint" id="cayu-sign-in-code-hint">${get('password.signInCodeHint')}</span>
                    <input class="pf-input" id="cayu-sign-in-code" name="code" required maxlength="20"
                        autocomplete="one-time-code" autocapitalize="none" spellcheck="false" aria-describedby="cayu-sign-in-code-hint">
                </div>
                <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${icon('lock')} ${get('password.signIn')}</button>
            </form>`;
    }

    /** Sign in with password and code instead: first a button, then the form — nothing while signing in works only with a passkey. */
    _passwordChoice(busy, password) {
        if (!passwordOffered()) {
            return '';
        }
        if (password) {
            return this._passwordForm(busy);
        }
        return html`
            <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${() => this._set({ password: true, error: null })}">
                ${icon('lock')} ${get('password.signInInstead')}
            </button>`;
    }

    view() {
        const { busy, error, password } = this.state;
        return html`
            <main class="cayu-auth">
                <div class="pf-card cayu-auth__card">
                    <span class="pf-nav__logo">${icon('world', 24)}</span>
                    ${this.setupRequired ? html`
                        <h1 class="pf-page__title">${get('auth.setupTitle')}</h1>
                        <p class="pf-page__subtitle">${get('auth.setupText')}</p>
                        ${errorBanner(error)}
                        <form class="cayu-auth__form" @submit="${(event) => this._setup(event)}">
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-setup-code">${get('auth.setupCode')}</label>
                                <span class="pf-hint" id="cayu-setup-code-hint">${get('auth.setupCodeHint')}</span>
                                <input class="pf-input" id="cayu-setup-code" name="code" required maxlength="${SETUP_CODE_MAX}" autocomplete="off"
                                    aria-describedby="cayu-setup-code-hint">
                            </div>
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-setup-name">${get('auth.yourName')}</label>
                                <input class="pf-input" id="cayu-setup-name" name="name" required maxlength="100" autocomplete="name">
                            </div>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('auth.setupNext')}</button>
                        </form>
                        <p class="pf-hint">${get('auth.haveAPasskey')}</p>
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._signIn()}">
                            ${icon('key')} ${get('auth.signIn')}
                        </button>
                        <!-- someone invited before the first admin (password + code) signs in here too -->
                        ${this._passwordChoice(busy, password)}
                    ` : html`
                        <h1 class="pf-page__title">${get('auth.title')}</h1>
                        <p class="pf-page__subtitle">${get('auth.text')}</p>
                        ${errorBanner(error)}
                        <button type="button" class="pf-btn pf-btn--filled" ?disabled="${busy}" @click="${() => this._signIn()}">
                            ${icon('key')} ${get('auth.signIn')}
                        </button>
                        ${this._oidcChoice()}
                        ${this._passwordChoice(busy, password)}
                        <p class="pf-hint">${get('auth.noPasskey')}</p>
                    `}
                </div>
            </main>
        `;
    }
}

customElements.define('cayu-login-page', LoginPage);
