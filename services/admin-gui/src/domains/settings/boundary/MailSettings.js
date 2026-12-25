import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { MAIL_SECURITY } from '../../../shared/contracts.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { openMail, resetMailServer, saveMailServer, saveWarningsTo, sendTestMail } from '../control/MailRequests.js';
import { mailDraftChanged, passwordTyped, securityChosen, testAddressTyped, warningsAddressTyped } from '../entity/MailSlice.js';
import { passwordKept, passwordMissing } from '../entity/MailDraft.js';
import { EMAIL_MAX } from '../../../shared/utils/textLimits.js';

/**
 * <cayu-mail-settings>: the mail server the forms send their mails over — changed here without a restart. A test
 * mail goes out with what is typed (before saving), so a mistake shows before it counts. The password is never shown:
 * left empty, the saved one stays — for another host or port it has to be typed again. Below, on its own, where the mails of a warning go (Settings → State of the server checks, the server mails):
 * saved apart from the mail server — that one may well be the installation's, which this form must not turn into a setting of its own.
 * The state lives in the store (entity/MailSlice.js).
 */
class MailSettings extends BaseElement {
    extractState(state) {
        return state.mail;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openMail());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveMailServer());
    }

    /** Only with the fields of the mail server and the address filled in as the browser checks them. */
    _test() {
        const form = this.querySelector('form');
        const to = this.querySelector('#cayu-mail-to');
        if (!form.reportValidity() || !to.reportValidity()) {
            return;
        }
        store.dispatch(sendTestMail());
    }

    _saveWarnings(event) {
        event.preventDefault();
        store.dispatch(saveWarningsTo());
    }

    _warningsView() {
        const { warnings, busy } = this.state;
        let hint = get('settings.mail.warningsHintNone');
        if (warnings.defaultTo) {
            hint = get('settings.mail.warningsHint', { mail: warnings.defaultTo });
        }
        return html`
            <form class="cayu-mail-settings__warnings" aria-labelledby="cayu-mail-warnings-title" @submit="${(event) => this._saveWarnings(event)}">
                <h3 class="pf-label" id="cayu-mail-warnings-title">${get('settings.mail.warningsTitle')}</h3>
                <cayu-input control-id="cayu-mail-warnings" type="email" autocomplete="email" maxlength="${EMAIL_MAX}" .label="${get('settings.mail.warningsTo')}"
                    .hint="${hint}" .placeholder="${warnings.defaultTo ?? null}" .value="${warnings.to}"
                    @field-change="${(event) => store.dispatch(warningsAddressTyped(event.detail.value))}"></cayu-input>
                <div class="pf-section__actions">
                    <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${busy}">${get('settings.mail.warningsSave')}</button>
                </div>
            </form>`;
    }

    /** A field of the mail server: its text keys by its name, typed into the draft. */
    _field(name, type, extra = {}) {
        return html`
            <cayu-input control-id="cayu-mail-${name}" type="${type}" autocomplete="${extra.autocomplete ?? 'off'}" ?required="${extra.required}"
                .min="${extra.min ?? null}" .max="${extra.max ?? null}" .maxlength="${extra.maxlength ?? null}"
                .label="${get(`settings.mail.fields.${name}`)}" .hint="${extra.hint}" .value="${this.state.draft[name] ?? ''}"
                @field-change="${(event) => store.dispatch(mailDraftChanged({ [name]: event.detail.value }))}"></cayu-input>`;
    }

    view() {
        const { loading, draft, saved, password, to, busy, message, error } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-mail">${get('settings.mail.title')}</h2>`;
        if (loading || !draft) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">${title}${errorBanner(infoText(error))}</section>`;
        }
        let source = 'settings.mail.fromInstallation';
        if (saved.source === 'admin') {
            source = 'settings.mail.fromAdmin';
        }
        let passwordHint = 'settings.mail.hints.password';
        if (passwordKept(draft, saved)) {
            passwordHint = 'settings.mail.hints.passwordSaved';
        } else if (passwordMissing(draft, saved)) {
            passwordHint = 'settings.mail.hints.passwordAgain';
        }
        let testLabel = 'settings.mail.test';
        if (busy) {
            testLabel = 'settings.mail.sending';
        }
        const securities = Object.values(MAIL_SECURITY).map(security => ({ value: security, label: get(`settings.mail.security.${security}`) }));
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-mail">
                ${title}
                <p class="pf-hint">${get(source)}</p>
                ${saved.testMode ? html`<div class="pf-banner pf-banner--info">${get('settings.mail.testMode')}</div>` : ''}
                <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                <!-- two forms in this card: each with its own name (the mail server = the card's title) -->
                <form class="cayu-mail-settings__form" aria-labelledby="cayu-settings-mail" @submit="${(event) => this._save(event)}">
                    ${this._field('host', 'text', { required: true, maxlength: 253, hint: get('settings.mail.hints.host') })}
                    <cayu-select control-id="cayu-mail-security" .label="${get('settings.mail.fields.security')}" .value="${draft.security}"
                        .options="${securities}" @field-change="${(event) => store.dispatch(securityChosen(event.detail.value))}"></cayu-select>
                    ${this._field('port', 'number', { required: true, min: 1, max: 65535, hint: get('settings.mail.hints.port') })}
                    ${this._field('username', 'text', { maxlength: EMAIL_MAX, autocomplete: 'username', hint: get('settings.mail.hints.username') })}
                    <cayu-input control-id="cayu-mail-password" type="password" autocomplete="new-password" maxlength="500" ?required="${passwordMissing(draft, saved)}"
                        .label="${get('settings.mail.fields.password')}" .hint="${get(passwordHint)}" .value="${password}"
                        @field-change="${(event) => store.dispatch(passwordTyped(event.detail.value))}"></cayu-input>
                    ${this._field('from', 'email', { required: true, maxlength: EMAIL_MAX, hint: get('settings.mail.hints.from') })}
                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('common.save')}</button>
                        ${saved.source === 'admin' ? html`<button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}"
                            @click="${() => store.dispatch(resetMailServer())}">${get('settings.mail.reset')}</button>` : nothing}
                    </div>
                </form>
                <div class="cayu-mail-settings__test">
                    <cayu-input control-id="cayu-mail-to" type="email" autocomplete="email" required maxlength="${EMAIL_MAX}" .label="${get('settings.mail.testTo')}"
                        .hint="${get('settings.mail.testHint')}" .value="${to}"
                        @field-change="${(event) => store.dispatch(testAddressTyped(event.detail.value))}"></cayu-input>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._test()}">${get(testLabel)}</button>
                    </div>
                </div>
                ${this._warningsView()}
            </section>`;
    }
}

customElements.define('cayu-mail-settings', MailSettings);
