import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { loadMail, loadWarnings, resetMail, saveMail, saveWarnings, testMail } from '../control/SettingsControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { MAIL_SECURITY } from '../../../shared/contracts.js';

/** The usual port of each kind of encryption — chosen along when the port was the other usual one. */
const PORTS = { [MAIL_SECURITY.STARTTLS]: 587, [MAIL_SECURITY.TLS]: 465 };

/**
 * <cayu-mail-settings>: the mail server the forms send their mails over — changed here without a restart. A test
 * mail goes out with what is typed (before saving), so a mistake shows before it counts. The password is never shown:
 * left empty, the saved one stays. Below, on its own, where the mails of a warning go (Settings → State of the server checks, the server mails):
 * saved apart from the mail server — that one may well be the installation's, which this form must not turn into a setting of its own.
 */
class MailSettings extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, saved: null, password: '', to: '', warnings: null, busy: false, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [saved, warnings] = await Promise.all([loadMail(), loadWarnings()]);
            this._set({ loading: false, saved, form: { ...saved }, password: '', warnings });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    /** What is typed, as the server takes it: an empty password keeps the saved one. */
    _typed() {
        const { form, password } = this.state;
        return { host: form.host.trim(), port: Number(form.port), security: form.security, username: form.username?.trim() || null,
            from: form.from.trim(), password: password === '' ? null : password };
    }

    async _save(event) {
        event.preventDefault();
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await saveMail(this._typed());
            this._set({ busy: false, saved, form: { ...saved }, password: '', message: get('settings.mail.saved') });
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'settings.mail.invalid') });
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
            const result = await testMail({ settings: this._typed(), to: this.state.to.trim() });
            this._set({ busy: false, message: get(result.testMode ? 'settings.mail.testedInTestMode' : 'settings.mail.tested', { to: this.state.to.trim() }) });
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'settings.mail.invalid') });
        }
    }

    async _saveWarnings(event) {
        event.preventDefault();
        this._set({ busy: true, message: null, error: null });
        try {
            const warnings = await saveWarnings({ to: this.state.warnings.to.trim() });
            const message = warnings.to
                ? get('settings.mail.warningsSaved', { to: warnings.to })
                : get('settings.mail.warningsSavedDefault');
            this._set({ busy: false, warnings, message });
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'settings.mail.warningsInvalid') });
        }
    }

    _warningsView() {
        const { warnings, busy } = this.state;
        const hint = warnings.defaultTo
            ? get('settings.mail.warningsHint', { mail: warnings.defaultTo })
            : get('settings.mail.warningsHintNone');
        return html`
            <form class="cayu-mail-settings__warnings" aria-labelledby="cayu-mail-warnings-title" @submit="${(event) => this._saveWarnings(event)}">
                <h3 class="pf-label" id="cayu-mail-warnings-title">${get('settings.mail.warningsTitle')}</h3>
                <div class="pf-field">
                    <label class="pf-field__label" for="cayu-mail-warnings">${get('settings.mail.warningsTo')}</label>
                    <span class="pf-hint" id="cayu-mail-warnings-hint">${hint}</span>
                    <input class="pf-input" id="cayu-mail-warnings" type="email" autocomplete="email" maxlength="254"
                        aria-describedby="cayu-mail-warnings-hint" placeholder="${warnings.defaultTo ?? nothing}"
                        .value="${warnings.to}" @input="${(event) => { warnings.to = event.target.value; }}">
                </div>
                <div class="pf-section__actions">
                    <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${busy}">${get('settings.mail.warningsSave')}</button>
                </div>
            </form>`;
    }

    async _reset() {
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await resetMail();
            this._set({ busy: false, saved, form: { ...saved }, password: '', message: get('settings.mail.resetDone') });
        } catch (err) {
            this._set({ busy: false, error: errorText(err, 'settings.mail.invalid') });
        }
    }

    _security(security) {
        const { form } = this.state;
        // the port of the other kind was still there: the usual one of this kind
        if (Number(form.port) === PORTS[form.security]) {
            form.port = PORTS[security];
        }
        form.security = security;
        this.triggerViewUpdate();
    }

    view() {
        const { loading, form, saved, password, to, busy, message, error } = this.state;
        if (loading || !form) {
            return html`
                <section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">
                    <h2 class="pf-section__title" id="cayu-settings-mail">${get('settings.mail.title')}</h2>
                    ${errorBanner(error)}
                </section>`;
        }
        const field = (name, type, extra = {}) => html`
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-mail-${name}">${get(`settings.mail.fields.${name}`)}</label>
                ${extra.hint ? html`<span class="pf-hint" id="cayu-mail-${name}-hint">${extra.hint}</span>` : ''}
                <input class="pf-input" id="cayu-mail-${name}" type="${type}" autocomplete="${extra.autocomplete ?? 'off'}"
                    ?required="${extra.required}" min="${extra.min ?? nothing}" max="${extra.max ?? nothing}" maxlength="${extra.maxlength ?? nothing}"
                    aria-describedby="${extra.hint ? `cayu-mail-${name}-hint` : nothing}"
                    .value="${extra.value ?? form[name] ?? ''}" @input="${extra.onInput ?? ((event) => { form[name] = event.target.value; })}">
            </div>`;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">
                <h2 class="pf-section__title" id="cayu-settings-mail">${get('settings.mail.title')}</h2>
                <p class="pf-hint">${get(saved.source === 'admin' ? 'settings.mail.fromAdmin' : 'settings.mail.fromInstallation')}</p>
                ${saved.testMode ? html`<div class="pf-banner pf-banner--info">${get('settings.mail.testMode')}</div>` : ''}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                <!-- two forms in this card: each with its own name (the mail server = the card's title) -->
                <form class="cayu-mail-settings__form" aria-labelledby="cayu-settings-mail" @submit="${(event) => this._save(event)}">
                    ${field('host', 'text', { required: true, maxlength: 253, hint: get('settings.mail.hints.host') })}
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-mail-security">${get('settings.mail.fields.security')}</label>
                        <select class="pf-input pf-input--select" id="cayu-mail-security" @change="${(event) => this._security(event.target.value)}">
                            ${Object.values(MAIL_SECURITY).map(security => html`
                                <option value="${security}" ?selected="${form.security === security}">${get(`settings.mail.security.${security}`)}</option>`)}
                        </select>
                    </div>
                    ${field('port', 'number', { required: true, min: 1, max: 65535, hint: get('settings.mail.hints.port') })}
                    ${field('username', 'text', { maxlength: 254, autocomplete: 'username', hint: get('settings.mail.hints.username') })}
                    ${field('password', 'password', { maxlength: 500, autocomplete: 'new-password', value: password,
                        hint: get(saved.hasPassword ? 'settings.mail.hints.passwordSaved' : 'settings.mail.hints.password'),
                        onInput: (event) => { this.state.password = event.target.value; } })}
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
                        <span class="pf-hint" id="cayu-mail-to-hint">${get('settings.mail.testHint')}</span>
                        <input class="pf-input" id="cayu-mail-to" type="email" autocomplete="email" required maxlength="254"
                            aria-describedby="cayu-mail-to-hint" .value="${to}" @input="${(event) => { this.state.to = event.target.value; }}">
                    </div>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._test()}">
                            ${get(busy ? 'settings.mail.sending' : 'settings.mail.test')}</button>
                    </div>
                </div>
                ${this._warningsView()}
            </section>`;
    }
}

customElements.define('cayu-mail-settings', MailSettings);
