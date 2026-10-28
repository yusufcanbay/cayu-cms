import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { languageName, pageTitle } from '../../../shared/utils/views.js';
import { loadPages } from '../../pages/control/PageControl.js';
import { loadHomePage, loadLanguages, loadSite, saveHomePage, saveSite } from '../control/SettingsControl.js';
import './MailSettings.js';

/**
 * Website settings: name, languages (default, further ones, easy language) and home page — and, apart from them, the
 * mail server of the forms and the export.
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

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        const [site, languages, home, pages] = await Promise.all([loadSite(), loadLanguages(), loadHomePage(), loadPages()]);
        this._set({
            loading: false,
            supported: languages.supported,
            easySupported: languages.easySupported,
            pages: pages.filter(page => page.type === 'PAGE'),
            form: {
                name: site.name,
                defaultLanguage: site.defaultLanguage,
                languages: [...site.languages],
                easyLanguages: [...site.easyLanguages],
                homePageId: home.pageId ?? '',
            },
        });
    }

    _toggle(list, value, on) {
        const { form } = this.state;
        form[list] = on ? [...new Set([...form[list], value])] : form[list].filter(v => v !== value);
        if (list === 'languages' && !on) {
            form.easyLanguages = form.easyLanguages.filter(v => v !== value);
        }
        this.triggerViewUpdate();
    }

    async _save(e) {
        e.preventDefault();
        const { form } = this.state;
        this._set({ saving: true, message: null, error: null });
        try {
            await saveSite({
                name: form.name.trim(),
                defaultLanguage: form.defaultLanguage,
                languages: form.languages,
                easyLanguages: form.easyLanguages,
                theme: 'klar',
            });
            await saveHomePage(form.homePageId || null);
            this._set({ saving: false, message: get('settings.saved') });
        } catch (err) {
            const code = errorCode(err);
            const text = code ? get(`errors.${code}`) : get('errors.generic');
            this._set({ saving: false, error: text.startsWith('[') ? get('errors.generic') : text });
        }
    }

    view() {
        const { loading, form, supported, easySupported, pages, saving, message, error } = this.state;
        if (loading) {
            return html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`;
        }
        return html`
            <div class="pf-page pf-page--narrow">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('settings.title')}</h1>
                        <p class="pf-page__subtitle">${get('settings.subtitle')}</p>
                    </div>
                </div>
                <cayu-notice .message="${message}"></cayu-notice>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                <form class="cayu-settings__form" @submit="${(e) => this._save(e)}">

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-site">
                    <h2 class="pf-section__title" id="cayu-settings-site">${get('settings.website')}</h2>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-name">${get('settings.name')}</label>
                        <span class="pf-field__hint" id="cayu-settings-name-hint">${get('settings.nameHint')}</span>
                        <input class="pf-input" id="cayu-settings-name" required maxlength="100" aria-describedby="cayu-settings-name-hint"
                            .value="${form.name}" @input="${(e) => { form.name = e.target.value; }}">
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-home">${get('settings.homePage')}</label>
                        <select class="pf-input pf-input--select" id="cayu-settings-home"
                            @change="${(e) => { form.homePageId = e.target.value; }}">
                            <option value="" ?selected="${!form.homePageId}">${get('settings.noHomePage')}</option>
                            ${pages.map(page => html`
                                <option value="${page.id}" ?selected="${page.id === form.homePageId}">${pageTitle(page, form.defaultLanguage)}</option>`)}
                        </select>
                    </div>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-languages">
                    <h2 class="pf-section__title" id="cayu-settings-languages">${get('settings.languages')}</h2>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-settings-default">${get('settings.defaultLanguage')}</label>
                        <select class="pf-input pf-input--select" id="cayu-settings-default"
                            @change="${(e) => { form.defaultLanguage = e.target.value; this._toggle('languages', e.target.value, true); }}">
                            ${supported.map(code => html`
                                <option value="${code}" lang="${code}" ?selected="${code === form.defaultLanguage}">${languageName(code)}</option>`)}
                        </select>
                    </div>
                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.furtherLanguages')}</legend>
                        <p class="pf-field__hint">${get('settings.languagesHint')}</p>
                        ${supported.filter(code => code !== form.defaultLanguage).map(code => html`
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${form.languages.includes(code)}"
                                    @change="${(e) => this._toggle('languages', code, e.target.checked)}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label" lang="${code}">${languageName(code)}</span>
                            </label>`)}
                    </fieldset>
                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.easyLanguage')}</legend>
                        <p class="pf-field__hint">${get('settings.easyHint')}</p>
                        ${easySupported.filter(code => form.languages.includes(code) || code === form.defaultLanguage).map(code => html`
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${form.easyLanguages.includes(code)}"
                                    @change="${(e) => this._toggle('easyLanguages', code, e.target.checked)}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label">${get(`settings.easyFor.${code}`)}</span>
                            </label>`)}
                    </fieldset>
                </section>

                <div class="pf-page__footer-actions">
                    <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('common.save')}</button>
                </div>
                </form>

                <!-- own forms, apart from the settings above: the mail server (saved on its own), the export (a download) -->
                <cayu-mail-settings></cayu-mail-settings>

                <section class="pf-card pf-section" aria-labelledby="cayu-settings-export">
                    <h2 class="pf-section__title" id="cayu-settings-export">${get('settings.export.title')}</h2>
                    <p class="pf-section__subtitle" id="cayu-settings-export-hint">${get('settings.export.hint')}</p>
                    <div class="pf-section__actions">
                        <a class="pf-btn pf-btn--outlined" href="/api/admin/export" download aria-describedby="cayu-settings-export-hint">
                            ${icon('download')} ${get('settings.export.button')}
                        </a>
                    </div>
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-settings-page', SettingsPage);
