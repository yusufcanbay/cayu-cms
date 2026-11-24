import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { languageName, pageTitle } from '../../../shared/utils/views.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { loadHomePage, loadLanguages, loadSite, saveHomePage, saveSite } from '../control/SettingsControl.js';
import './MailSettings.js';
import './CountrySettings.js';
import './ServerHealth.js';
import './SiteImport.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { ensureConfirmed } from '../../auth/boundary/ConfirmPasskeyDialog.js';
import { PAGE_TYPE } from '../../../shared/contracts.js';

/**
 * Website settings: name, languages (default, further ones, easy language) and home page — and, apart from them, the
 * mail server of the forms, the export and the import.
 */
class SettingsPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, supported: [], easySupported: [], pages: [], saving: false, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        const [site, languages, home, pages] = await Promise.all([loadSite(), loadLanguages(), loadHomePage(), loadPages()]);
        this._set({
            loading: false,
            supported: languages.supported,
            easySupported: languages.easySupported,
            pages: pages.filter(page => page.type === PAGE_TYPE.PAGE),
            form: {
                name: site.name,
                defaultLanguage: site.defaultLanguage,
                languages: [...site.languages],
                easyLanguages: [...site.easyLanguages],
                homePageId: home.pageId ?? '',
                searchEngines: site.searchEngines !== false,
            },
        });
    }

    _toggle(list, value, on) {
        const { form } = this.state;
        form[list] = on ? [...new Set([...form[list], value])] : form[list].filter(language => language !== value);
        if (list === 'languages' && !on) {
            form.easyLanguages = form.easyLanguages.filter(language => language !== value);
        }
        this.triggerViewUpdate();
    }

    /** The whole website as a ZIP — protected like other dangerous actions: passkey once more, then the download. */
    async _export() {
        if (await ensureConfirmed()) {
            location.assign(this.state.exportRevisions ? '/api/admin/export?revisions=true' : '/api/admin/export');
        }
    }

    async _save(event) {
        event.preventDefault();
        const { form } = this.state;
        this._set({ saving: true, message: null, error: null });
        try {
            await saveSite({
                name: form.name.trim(),
                defaultLanguage: form.defaultLanguage,
                languages: form.languages,
                easyLanguages: form.easyLanguages,
                searchEngines: form.searchEngines,
                theme: 'klar',
            });
            await saveHomePage(form.homePageId || null);
            this._set({ saving: false, message: get('settings.saved') });
        } catch (err) {
            this._set({ saving: false, error: errorText(err) });
        }
    }

    /** No start page, or one of the pages by its title in the default language. */
    _homePageOptions(pages, language) {
        const none = { value: '', label: get('settings.noHomePage') };
        return [none, ...pages.map(page => ({ value: page.id, label: pageTitle(page, language) }))];
    }

    view() {
        const { loading, form, supported, easySupported, pages, saving, message, error } = this.state;
        if (loading) {
            return spinner();
        }
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('settings.title'), get('settings.subtitle'))}
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}
                <form class="cayu-settings__form" @submit="${(event) => this._save(event)}">

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-site">
                    <h2 class="pf-section__title" id="cayu-settings-site">${get('settings.website')}</h2>
                    <cayu-input control-id="cayu-settings-name" required maxlength="100" .label="${get('settings.name')}"
                        .hint="${get('settings.nameHint')}" .value="${form.name}" @field-change="${(event) => { form.name = event.detail.value; }}"></cayu-input>
                    <cayu-select control-id="cayu-settings-home" .label="${get('settings.homePage')}" .value="${form.homePageId ?? ''}"
                        .options="${this._homePageOptions(pages, form.defaultLanguage)}"
                        @field-change="${(event) => { form.homePageId = event.detail.value; }}"></cayu-select>
                    <cayu-checkbox .label="${get('settings.searchEngines')}" .hint="${get('settings.searchEnginesHint')}" .checked="${form.searchEngines}"
                        @field-change="${(event) => { form.searchEngines = event.detail.value; }}"></cayu-checkbox>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-languages">
                    <h2 class="pf-section__title" id="cayu-settings-languages">${get('settings.languages')}</h2>
                    <cayu-select control-id="cayu-settings-default" .label="${get('settings.defaultLanguage')}" .value="${form.defaultLanguage}"
                        .options="${supported.map(code => ({ value: code, label: languageName(code), lang: code }))}"
                        @field-change="${(event) => { form.defaultLanguage = event.detail.value; this._toggle('languages', event.detail.value, true); }}"></cayu-select>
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

                <!-- own forms, apart from the settings above: the country and the mail server (saved on their own), the state of the server, the export (a download) -->
                <cayu-country-settings></cayu-country-settings>
                <cayu-mail-settings></cayu-mail-settings>
                <cayu-server-health></cayu-server-health>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-export">
                    <h2 class="pf-section__title" id="cayu-settings-export">${get('settings.export.title')}</h2>
                    <p class="pf-hint" id="cayu-settings-export-hint">${get('settings.export.hint')}</p>
                    <label class="pf-checkbox">
                        <input class="pf-checkbox__input" type="checkbox" .checked="${this.state.exportRevisions === true}"
                            aria-describedby="cayu-settings-export-revisions-hint" @change="${(event) => this._set({ exportRevisions: event.target.checked })}">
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
