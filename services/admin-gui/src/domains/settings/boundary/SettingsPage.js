import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { languageName, pageTitle } from '../../../shared/utils/views.js';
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
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-name">${get('settings.name')}</label>
                        <span class="pf-hint" id="cayu-settings-name-hint">${get('settings.nameHint')}</span>
                        <input class="pf-input" id="cayu-settings-name" required maxlength="100" aria-describedby="cayu-settings-name-hint"
                            .value="${form.name}" @input="${(event) => { form.name = event.target.value; }}">
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-home">${get('settings.homePage')}</label>
                        <select class="pf-input pf-input--select" id="cayu-settings-home"
                            @change="${(event) => { form.homePageId = event.target.value; }}">
                            <option value="" ?selected="${!form.homePageId}">${get('settings.noHomePage')}</option>
                            ${pages.map(page => html`
                                <option value="${page.id}" ?selected="${page.id === form.homePageId}">${pageTitle(page, form.defaultLanguage)}</option>`)}
                        </select>
                    </div>
                    <div class="pf-field">
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" aria-describedby="cayu-settings-search-engines-hint"
                                .checked="${form.searchEngines}" @change="${(event) => { form.searchEngines = event.target.checked; }}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('settings.searchEngines')}</span>
                        </label>
                        <span class="pf-hint" id="cayu-settings-search-engines-hint">${get('settings.searchEnginesHint')}</span>
                    </div>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-languages">
                    <h2 class="pf-section__title" id="cayu-settings-languages">${get('settings.languages')}</h2>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-default">${get('settings.defaultLanguage')}</label>
                        <select class="pf-input pf-input--select" id="cayu-settings-default"
                            @change="${(event) => { form.defaultLanguage = event.target.value; this._toggle('languages', event.target.value, true); }}">
                            ${supported.map(code => html`
                                <option value="${code}" lang="${code}" ?selected="${code === form.defaultLanguage}">${languageName(code)}</option>`)}
                        </select>
                    </div>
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
