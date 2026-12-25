import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';

/** Longest code of the app as typed or pasted: six digits, many apps put a space in the middle ("123 456"). */
const CODE_LENGTH = 7;
/** What is let through: "123456" ✓, "123 456" ✓, "12345" ✗, "12a456" ✗ — the server leaves the space out (Totp). */
const CODE_PATTERN = '[0-9]{3} ?[0-9]{3}';

/** The app secret in groups of four — easier to type into the app by hand (any 1–4 characters: "ABCDEFGH" → "ABCD EFGH"). */
const grouped = (secret) => secret.match(/.{1,4}/g).join(' ');

/**
 * Password + code instead of a passkey: login name, password twice, the authenticator app (QR code, or the key to type in) and the
 * code from the app. {@code onSubmit} gets { loginName, password, code }; mismatching passwords are caught by the caller.
 */
export function passwordSetupForm({ totp, busy, onSubmit, onBack }) {
    const submit = (event) => {
        event.preventDefault();
        const form = event.target;
        onSubmit({
            loginName: form.elements.loginName.value.trim(),
            password:  form.elements.password.value,
            repeated:  form.elements.repeated.value,
            code:      form.elements.code.value.trim(),
        });
    };
    return html`
        <form class="cayu-auth__form" @submit="${submit}">
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-login-name">${get('password.loginName')}</label>
                <span class="pf-hint" id="cayu-login-name-hint">${get('password.loginNameHint')}</span>
                <input class="pf-input" id="cayu-login-name" name="loginName" required minlength="3" maxlength="50" pattern="\\S+"
                    autocomplete="username" autocapitalize="none" spellcheck="false" aria-describedby="cayu-login-name-hint">
            </div>
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-new-password">${get('password.password')}</label>
                <span class="pf-hint" id="cayu-new-password-hint">${get('password.passwordHint')}</span>
                <input class="pf-input" id="cayu-new-password" name="password" type="password" required minlength="12" maxlength="200"
                    autocomplete="new-password" aria-describedby="cayu-new-password-hint">
            </div>
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-repeat-password">${get('password.repeat')}</label>
                <input class="pf-input" id="cayu-repeat-password" name="repeated" type="password" required minlength="12" maxlength="200"
                    autocomplete="new-password">
            </div>

            <fieldset class="cayu-totp">
                <legend class="pf-field__label">${get('password.appTitle')}</legend>
                <p class="pf-hint">${get('password.appText')}</p>
                ${totp ? html`
                    <img class="cayu-totp__qr" src="data:image/svg+xml;charset=utf-8,${encodeURIComponent(totp.qrSvg)}"
                        alt="${get('password.qrAlt')}" width="200" height="200">
                    <p class="pf-hint">${get('password.typeKey')}</p>
                    <code class="pf-code cayu-totp__secret" aria-label="${get('password.keyLabel')}">${grouped(totp.secret)}</code>
                    <a class="pf-btn pf-btn--text cayu-totp__open" href="${totp.uri}">${icon('device-mobile')} ${get('password.openApp')}</a>`
                : html`<div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div>`}
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-setup-totp">${get('password.code')}</label>
                    <span class="pf-hint" id="cayu-setup-totp-hint">${get('password.codeHint')}</span>
                    <input class="pf-input" id="cayu-setup-totp" name="code" required inputmode="numeric" maxlength="${CODE_LENGTH}" pattern="${CODE_PATTERN}"
                        autocomplete="one-time-code" aria-describedby="cayu-setup-totp-hint">
                </div>
            </fieldset>

            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy || !totp}">${icon('lock')} ${get('password.setUp')}</button>
            <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${onBack}">${get('password.back')}</button>
        </form>`;
}
