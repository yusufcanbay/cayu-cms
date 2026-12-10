import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { pageTitle } from '../../../shared/utils/views.js';
import { homePageChoices } from '../../settings/entity/SettingsDraft.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { openRegistrationSettings, saveRegistrationSettings } from '../control/RegistrationSettingsRequests.js';
import { registrationSettingChanged } from '../entity/RegistrationSettingsSlice.js';

/** Bounds of the time to keep — the server checks the same (RegistrationSettings): at least a day, at most a year. */
const MIN_KEEP_DAYS = 1;
const MAX_KEEP_DAYS = 365;
/** An address longer than this cannot be delivered (RFC 5321). */
const MAX_EMAIL = 254;

/**
 * The card of the registration for dates in the settings, admins only: how long the people are kept, a mail to the website on a new one, whether only
 * admins see them, the privacy page the form links to. The people running the website decide how sensitive their data is.
 */
class RegistrationSettings extends BaseElement {
    extractState(state) {
        return { ...state.registrationSettings, pages: homePageChoices(state.pages.list), language: state.settings.draft?.defaultLanguage };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openRegistrationSettings());
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveRegistrationSettings());
    }

    _changed(name, value) {
        store.dispatch(registrationSettingChanged({ name, value }));
    }

    /** No page, or one of the pages by its title in the default language. */
    _pageOptions(pages, language) {
        const none = { value: '', label: get('settings.registration.noPage') };
        return [none, ...pages.map(page => ({ value: page.id, label: pageTitle(page, language) }))];
    }

    view() {
        const { loading, draft, saving, message, error, pages, language } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-registration">
                <h2 class="pf-section__title" id="cayu-settings-registration">${get('settings.registration.title')}</h2>
                <p class="pf-hint">${get('settings.registration.hint')}</p>
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                ${loading || !draft ? '' : html`
                    <form @submit="${(event) => this._save(event)}">
                        <cayu-select control-id="cayu-registration-privacy" .label="${get('settings.registration.privacyPage')}"
                            .hint="${get('settings.registration.privacyPageHint')}" .value="${draft.privacyPage}" .options="${this._pageOptions(pages, language)}"
                            @field-change="${(event) => this._changed('privacyPage', event.detail.value)}"></cayu-select>
                        <cayu-input control-id="cayu-registration-keep" type="number" inputmode="numeric" min="${MIN_KEEP_DAYS}" max="${MAX_KEEP_DAYS}" required
                            .label="${get('settings.registration.keepDays')}" .hint="${get('settings.registration.keepDaysHint')}" .value="${draft.keepDays}"
                            @field-change="${(event) => this._changed('keepDays', event.detail.value)}"></cayu-input>
                        <cayu-input control-id="cayu-registration-notify" type="email" autocomplete="email" maxlength="${MAX_EMAIL}"
                            .label="${get('settings.registration.notifyEmail')}" .hint="${get('settings.registration.notifyEmailHint')}" .value="${draft.notifyEmail}"
                            @field-change="${(event) => this._changed('notifyEmail', event.detail.value)}"></cayu-input>
                        <cayu-checkbox .label="${get('settings.registration.adminsOnly')}" .hint="${get('settings.registration.adminsOnlyHint')}"
                            .checked="${draft.adminsOnly}" @field-change="${(event) => this._changed('adminsOnly', event.detail.value)}"></cayu-checkbox>
                        <div class="pf-section__actions">
                            <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${saving}">${get('settings.registration.save')}</button>
                        </div>
                    </form>`}
            </section>`;
    }
}

customElements.define('cayu-registration-settings', RegistrationSettings);
