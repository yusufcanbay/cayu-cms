import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { languageName, pageTitle } from '../../../shared/utils/views.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import store from '../../../store/Store.js';
import { openSettings, saveSettings } from '../control/SettingsRequests.js';
import { defaultLanguageChosen, draftChanged, exportRevisionsChosen, languageToggled } from '../entity/SettingsSlice.js';
import { homePageChoices } from '../entity/SettingsDraft.js';
import './MailSettings.js';
import './CountrySettings.js';
import './ServerHealth.js';
import './SiteImport.js';
import '../../review/boundary/ReviewSettings.js';
import './FrameSettings.js';
import './SocialSettings.js';
import '../../registrations/boundary/RegistrationSettings.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { ensureConfirmed } from '../../auth/boundary/ConfirmPasskeyDialog.js';

/**
 * Website settings: name, languages (default, further ones, easy language) and home page — and, apart from them, the
 * mail server of the forms, the export and the import.
 */
class SettingsPage extends BaseElement {
    /** The page, its draft and what saving said (entity/SettingsSlice.js); the pages for the start page from the pages slice. */
    extractState(state) {
        return { ...state.settings, pages: homePageChoices(state.pages.list) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openSettings());
    }

    _toggle(list, code, on) {
        store.dispatch(languageToggled({ list, code, on }));
    }

    /** The whole website as a ZIP — protected like other dangerous actions: passkey once more, then the download. */
    async _export() {
        if (await ensureConfirmed()) {
            location.assign(this.state.exportRevisions ? '/api/admin/export?revisions=true' : '/api/admin/export');
        }
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveSettings());
    }

    /** No start page, or one of the pages by its title in the default language. */
    _homePageOptions(pages, language) {
        const none = { value: '', label: get('settings.noHomePage') };
        return [none, ...pages.map(page => ({ value: page.id, label: pageTitle(page, language) }))];
    }

    view() {
        const { loading, draft: form, supported, easySupported, pages, saving, message, error } = this.state;
        if (loading) {
            return spinner();
        }
        if (!form) {
            return html`<div class="pf-page pf-page--narrow">${pageHeader(get('settings.title'), get('settings.subtitle'))}${errorBanner(infoText(error))}</div>`;
        }
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('settings.title'), get('settings.subtitle'))}
                <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                ${errorBanner(infoText(error))}
                <form class="cayu-settings__form" @submit="${(event) => this._save(event)}">

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-site">
                    <h2 class="pf-section__title" id="cayu-settings-site">${get('settings.website')}</h2>
                    <cayu-input control-id="cayu-settings-name" required maxlength="100" .label="${get('settings.name')}"
                        .hint="${get('settings.nameHint')}" .value="${form.name}" @field-change="${(event) => store.dispatch(draftChanged({ name: event.detail.value }))}"></cayu-input>
                    <cayu-select control-id="cayu-settings-home" .label="${get('settings.homePage')}" .value="${form.homePageId ?? ''}"
                        .options="${this._homePageOptions(pages, form.defaultLanguage)}"
                        @field-change="${(event) => store.dispatch(draftChanged({ homePageId: event.detail.value }))}"></cayu-select>
                    <cayu-checkbox .label="${get('settings.searchEngines')}" .hint="${get('settings.searchEnginesHint')}" .checked="${form.searchEngines}"
                        @field-change="${(event) => store.dispatch(draftChanged({ searchEngines: event.detail.value }))}"></cayu-checkbox>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-languages">
                    <h2 class="pf-section__title" id="cayu-settings-languages">${get('settings.languages')}</h2>
                    <cayu-select control-id="cayu-settings-default" .label="${get('settings.defaultLanguage')}" .value="${form.defaultLanguage}"
                        .options="${supported.map(code => ({ value: code, label: languageName(code), lang: code }))}"
                        @field-change="${(event) => store.dispatch(defaultLanguageChosen(event.detail.value))}"></cayu-select>
                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.furtherLanguages')}</legend>
                        <p class="pf-hint">${get('settings.languagesHint')}</p>
                        ${supported.filter(code => code !== form.defaultLanguage).map(code => html`
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${form.languages.includes(code)}"
                                    @change="${(event) => this._toggle('languages', code, event.target.checked)}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label" lang="${code}">${languageName(code)}</span>
                            </label>`)}
                    </fieldset>
                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.easyLanguage')}</legend>
                        <p class="pf-hint">${get('settings.easyHint')}</p>
                        ${easySupported.filter(code => form.languages.includes(code) || code === form.defaultLanguage).map(code => html`
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${form.easyLanguages.includes(code)}"
                                    @change="${(event) => this._toggle('easyLanguages', code, event.target.checked)}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label">${get(`settings.easyFor.${code}`)}</span>
                            </label>`)}
                    </fieldset>
                </section>

                <div class="pf-page__footer-actions">
                    <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                </div>
                </form>

                <!-- own forms, apart from the settings above: the social media links, the country and the mail server (saved on their own), the state of the server, the export (a download) -->
                <cayu-social-settings></cayu-social-settings>
                <cayu-country-settings></cayu-country-settings>
                <cayu-mail-settings></cayu-mail-settings>
                <cayu-review-settings></cayu-review-settings>
                <cayu-registration-settings></cayu-registration-settings>
                <cayu-frame-settings></cayu-frame-settings>
                <cayu-server-health></cayu-server-health>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-export">
                    <h2 class="pf-section__title" id="cayu-settings-export">${get('settings.export.title')}</h2>
                    <p class="pf-hint" id="cayu-settings-export-hint">${get('settings.export.hint')}</p>
                    <label class="pf-checkbox">
                        <input class="pf-checkbox__input" type="checkbox" .checked="${this.state.exportRevisions}"
                            aria-describedby="cayu-settings-export-revisions-hint" @change="${(event) => store.dispatch(exportRevisionsChosen(event.target.checked))}">
                        <span class="pf-checkbox__box" aria-hidden="true"></span>
                        <span class="pf-checkbox__label">${get('settings.export.revisions')}</span>
                    </label>
                    <span class="pf-hint" id="cayu-settings-export-revisions-hint">${get('settings.export.revisionsHint')}</span>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._export()}" aria-describedby="cayu-settings-export-hint">
                            ${icon('download')} ${get('settings.export.button')}
                        </button>
                    </div>
                </section>
                <cayu-site-import></cayu-site-import>
            </div>
        `;
    }
}

customElements.define('cayu-settings-page', SettingsPage);
