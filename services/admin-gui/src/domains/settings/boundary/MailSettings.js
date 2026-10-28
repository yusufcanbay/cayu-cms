import { html, nothing, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { loadMail, resetMail, saveMail, testMail } from '../control/SettingsControl.js';

/** The usual port of each kind of encryption — chosen along when the port was the other usual one. */
const PORTS = { starttls: 587, tls: 465 };

/**
 * <cayu-mail-settings>: the mail server the forms send their mails over — changed here without a restart. A test
 * mail goes out with what is typed (before saving), so a mistake shows before it counts. The password is never shown:
 * left empty, the saved one stays.
 */
class MailSettings extends HTMLElement {
    constructor() {
        super();
        this._state = { loading: true, form: null, saved: null, password: '', to: '', busy: false, message: null, error: null };
    }

    connectedCallback() {
        this._draw();
        this._load();
    }

    async _load() {
        try {
            const saved = await loadMail();
            this._set({ loading: false, saved, form: { ...saved }, password: '' });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    _set(changes) {
        Object.assign(this._state, changes);
        this._draw();
    }

    /** What is typed, as the server takes it: an empty password keeps the saved one. */
    _typed() {
        const { form, password } = this._state;
        return { host: form.host.trim(), port: Number(form.port), security: form.security, username: form.username?.trim() || null,
            from: form.from.trim(), password: password === '' ? null : password };
    }

    _errorText(err) {
        const code = errorCode(err);
        const text = code ? get(`errors.${code}`) : '';
        return text && !text.startsWith('[') ? text : get('settings.mail.invalid');
    }

    async _save(e) {
        e.preventDefault();
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await saveMail(this._typed());
            this._set({ busy: false, saved, form: { ...saved }, password: '', message: get('settings.mail.saved') });
        } catch (err) {
            this._set({ busy: false, error: this._errorText(err) });
        }
    }

    async _test() {
        const form = this.querySelector('form');
        const to = this.querySelector('#cayu-mail-to');
        if (!form.reportValidity() || !to.reportValidity()) {
            return;
        }
        this._set({ busy: true, message: null, error: null });
        try {
            const result = await testMail({ settings: this._typed(), to: this._state.to.trim() });
            this._set({ busy: false, message: get(result.testMode ? 'settings.mail.testedInTestMode' : 'settings.mail.tested', { to: this._state.to.trim() }) });
        } catch (err) {
            this._set({ busy: false, error: this._errorText(err) });
        }
    }

    async _reset() {
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await resetMail();
            this._set({ busy: false, saved, form: { ...saved }, password: '', message: get('settings.mail.resetDone') });
        } catch (err) {
            this._set({ busy: false, error: this._errorText(err) });
        }
    }

    _security(security) {
        const { form } = this._state;
        // the port of the other kind was still there: the usual one of this kind
        if (Number(form.port) === PORTS[form.security]) {
            form.port = PORTS[security];
        }
        form.security = security;
        this._draw();
    }

    _draw() {
        const { loading, form, saved, password, to, busy, message, error } = this._state;
        if (loading || !form) {
            render(html`
                <section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">
                    <h2 class="pf-section__title" id="cayu-settings-mail">${get('settings.mail.title')}</h2>
                    ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                </section>`, this);
            return;
        }
        const field = (name, type, extra = {}) => html`
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-mail-${name}">${get(`settings.mail.fields.${name}`)}</label>
                ${extra.hint ? html`<span class="pf-field__hint" id="cayu-mail-${name}-hint">${extra.hint}</span>` : ''}
                <input class="pf-input" id="cayu-mail-${name}" type="${type}" autocomplete="${extra.autocomplete ?? 'off'}"
                    ?required="${extra.required}" min="${extra.min ?? nothing}" max="${extra.max ?? nothing}" maxlength="${extra.maxlength ?? nothing}"
                    aria-describedby="${extra.hint ? `cayu-mail-${name}-hint` : nothing}"
                    .value="${extra.value ?? form[name] ?? ''}" @input="${extra.onInput ?? ((e) => { form[name] = e.target.value; })}">
            </div>`;
        render(html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">
                <h2 class="pf-section__title" id="cayu-settings-mail">${get('settings.mail.title')}</h2>
                <p class="pf-section__subtitle">${get(saved.source === 'admin' ? 'settings.mail.fromAdmin' : 'settings.mail.fromInstallation')}</p>
                ${saved.testMode ? html`<div class="pf-banner pf-banner--info">${get('settings.mail.testMode')}</div>` : ''}
                <cayu-notice .message="${message}"></cayu-notice>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                <form class="cayu-mail-settings__form" @submit="${(e) => this._save(e)}">
                    ${field('host', 'text', { required: true, maxlength: 253, hint: get('settings.mail.hints.host') })}
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-mail-security">${get('settings.mail.fields.security')}</label>
                        <select class="pf-input pf-input--select" id="cayu-mail-security" @change="${(e) => this._security(e.target.value)}">
                            ${Object.keys(PORTS).map(security => html`
                                <option value="${security}" ?selected="${form.security === security}">${get(`settings.mail.security.${security}`)}</option>`)}
                        </select>
                    </div>
                    ${field('port', 'number', { required: true, min: 1, max: 65535 })}
                    ${field('username', 'text', { maxlength: 254, autocomplete: 'username', hint: get('settings.mail.hints.username') })}
                    ${field('password', 'password', { maxlength: 500, autocomplete: 'new-password', value: password,
                        hint: get(saved.hasPassword ? 'settings.mail.hints.passwordSaved' : 'settings.mail.hints.password'),
                        onInput: (e) => { this._state.password = e.target.value; } })}
                    ${field('from', 'email', { required: true, maxlength: 254, hint: get('settings.mail.hints.from') })}
                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('common.save')}</button>
                        ${saved.source === 'admin' ? html`<button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}"
                            @click="${() => this._reset()}">${get('settings.mail.reset')}</button>` : ''}
                    </div>
                </form>
                <div class="cayu-mail-settings__test">
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-mail-to">${get('settings.mail.testTo')}</label>
                        <span class="pf-field__hint" id="cayu-mail-to-hint">${get('settings.mail.testHint')}</span>
                        <input class="pf-input" id="cayu-mail-to" type="email" autocomplete="email" required maxlength="254"
                            aria-describedby="cayu-mail-to-hint" .value="${to}" @input="${(e) => { this._state.to = e.target.value; }}">
                    </div>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._test()}">
                            ${get(busy ? 'settings.mail.sending' : 'settings.mail.test')}</button>
                    </div>
                </div>
            </section>`, this);
    }
}

customElements.define('cayu-mail-settings', MailSettings);
