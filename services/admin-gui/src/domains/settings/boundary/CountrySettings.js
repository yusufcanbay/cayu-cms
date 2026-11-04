import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { inAdminLanguage, languageName } from '../../../shared/utils/views.js';
import { loadBuiltInCountries, loadCountry, loadSite, saveCountry, takeBuiltInCountry, uploadCountry } from '../control/SettingsControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorCode } from '../../../shared/services/Action.js';
import { errorText } from '../../../shared/utils/errorText.js';

const ADDRESS_ORDERS = ['POSTAL_CODE_FIRST', 'CITY_FIRST'];

/**
 * <cayu-country-settings>: what the website takes from its country — phone links that work from abroad, the order of
 * a postal address, the name of its sign language, the pages its law asks for before a website goes online and the laws
 * an accessibility statement may follow. Filled in here (no file needed), taken from a country that comes
 * with CaYu, or passed on as a file: download to share or to start another country from, upload — checked like the form.
 * Texts per language of the website; those of other languages stay as they are.
 */
class CountrySettings extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, builtIn: [], languages: [], chosen: '', busy: false, message: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [country, builtIn, site] = await Promise.all([loadCountry(), loadBuiltInCountries(), loadSite()]);
            const languages = [site.defaultLanguage, ...site.languages.filter(language => language !== site.defaultLanguage)];
            this._set({ loading: false, form: this._copy(country), builtIn, languages, chosen: builtIn[0]?.code ?? '' });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    /** A copy to edit — the maps too, so typing changes nothing before it is saved. */
    _copy(country) {
        return {
            ...country,
            name: { ...country.name },
            phone: { ...country.phone },
            signLanguage: { ...country.signLanguage, name: { ...country.signLanguage.name }, slug: { ...country.signLanguage.slug } },
            legalPages: country.legalPages.map(page => ({ ...page, slug: { ...page.slug } })),
            jurisdictions: country.jurisdictions.map(law => ({ ...law, name: { ...law.name }, law: { ...law.law },
                enforcementHeading: { ...law.enforcementHeading }, enforcement: { ...law.enforcement }, schoolExemption: { ...law.schoolExemption } })),
        };
    }

    async _run(action, doneKey) {
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await action();
            this._set({ busy: false, form: this._copy(saved), message: get(doneKey, { country: this._name(saved) }) });
        } catch (err) {
            this._set({ busy: false, error: this._explained(err) });
        }
    }

    _save(event) {
        event.preventDefault();
        const { form } = this.state;
        const typed = { ...form, code: form.code.trim().toUpperCase(), name: this._filled(form.name),
            signLanguage: { ...form.signLanguage, abbreviation: form.signLanguage.abbreviation.trim(),
                name: this._filled(form.signLanguage.name), slug: this._filled(form.signLanguage.slug) },
            legalPages: form.legalPages.map(page => ({ key: page.key.trim(), slug: this._filled(page.slug) })),
            jurisdictions: form.jurisdictions.map(law => ({ key: law.key.trim(), name: this._filled(law.name), required: law.required,
                law: this._filled(law.law), enforcementHeading: this._filled(law.enforcementHeading), enforcement: this._filled(law.enforcement),
                schoolExemption: this._filled(law.schoolExemption) })) };
        this._run(() => saveCountry(typed), 'settings.country.saved');
    }

    _takeBuiltIn() {
        this._run(() => takeBuiltInCountry(this.state.chosen), 'settings.country.taken');
    }

    async _upload(event) {
        const file = event.target.files[0];
        event.target.value = '';
        if (!file) {
            return;
        }
        let content;
        try {
            content = JSON.parse(await file.text());
        } catch {
            // no JSON: told in words, the file is not sent
            this._set({ message: null, error: get('errors.country.unreadable') });
            return;
        }
        this._run(() => uploadCountry(content), 'settings.country.uploaded');
    }

    /** Texts without the empty ones — a language left empty is no text of it. */
    _filled(texts) {
        return Object.fromEntries(Object.entries(texts).map(([language, text]) => [language, text.trim()]).filter(([, text]) => text !== ''));
    }

    _name(country) {
        return inAdminLanguage(country.name) || country.code;
    }

    _add(list, entry) {
        this.state.form[list] = [...this.state.form[list], entry];
        this.triggerViewUpdate();
    }

    _remove(list, index) {
        this.state.form[list] = this.state.form[list].filter((_, at) => at !== index);
        this.triggerViewUpdate();
    }

    /** A mistake in a field names it with its label, not with its name in the file. */
    _explained(err) {
        const field = err?.response?.data?.details?.field;
        if (errorCode(err) === 'country.invalid' && field) {
            const [part] = field.split(/[.[]/);
            const label = get(`settings.country.fieldNames.${part}`);
            return get('settings.country.invalidField', { field: label.startsWith('[') ? field : label });
        }
        return errorText(err, 'errors.country.invalid');
    }

    _text(id, label, value, onInput, extra = {}) {
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${label}</label>
                ${extra.hint ? html`<span class="pf-hint" id="${id}-hint">${extra.hint}</span>` : ''}
                <input class="pf-input" id="${id}" type="text" autocomplete="off" ?required="${extra.required}" maxlength="${extra.maxlength ?? 100}"
                    pattern="${extra.pattern ?? '.*'}" aria-describedby="${extra.hint ? `${id}-hint` : ''}"
                    .value="${value ?? ''}" @input="${(event) => onInput(event.target.value)}">
            </div>`;
    }

    _textarea(id, label, value, onInput, hint) {
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${label}</label>
                ${hint ? html`<span class="pf-hint" id="${id}-hint">${hint}</span>` : ''}
                <textarea class="pf-input pf-input--textarea" id="${id}" rows="4" maxlength="5000" aria-describedby="${hint ? `${id}-hint` : ''}"
                    .value="${value ?? ''}" @input="${(event) => onInput(event.target.value)}"></textarea>
            </div>`;
    }

    /** One field per language of the website, e.g. "Name (Deutsch)" — the first one needed unless optional. */
    _perLanguage(id, labelKey, texts, extra = {}) {
        return this.state.languages.map((language, index) => {
            const label = get(labelKey, { language: languageName(language) });
            const onInput = (value) => { texts[language] = value; };
            return extra.long
                ? this._textarea(`${id}-${language}`, label, texts[language], onInput, index === 0 ? extra.hint : null)
                : this._text(`${id}-${language}`, label, texts[language], onInput, { ...extra, required: index === 0 && !extra.optional });
        });
    }

    /** The pages the law of the country asks for before a website goes online, found by their address. */
    _legalPages() {
        const { form, busy } = this.state;
        return html`
            <fieldset class="cayu-settings__group">
                <legend class="pf-field__label">${get('settings.country.legalPages')}</legend>
                <p class="pf-hint">${get('settings.country.legalPagesHint')}</p>
                ${form.legalPages.map((page, index) => html`
                    <div class="cayu-country-settings__entry">
                        ${this._text(`cayu-country-legal-${index}`, get('settings.country.fields.legalKey'), page.key, (value) => { page.key = value; },
                            { required: true, maxlength: 40, pattern: '[a-z0-9]+(-[a-z0-9]+)*', hint: get('settings.country.hints.key') })}
                        ${this._perLanguage(`cayu-country-legal-${index}-slug`, 'settings.country.fields.legalSlug', page.slug,
                            { pattern: '[a-z0-9]+(-[a-z0-9]+)*' })}
                        <div class="pf-section__actions">
                            <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${() => this._remove('legalPages', index)}">
                                ${get('settings.country.removeLegalPage', { page: page.key })}</button>
                        </div>
                    </div>`)}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._add('legalPages', { key: '', slug: {} })}">
                        ${get('settings.country.addLegalPage')}</button>
                </div>
            </fieldset>`;
    }

    /** The laws an accessibility statement may follow, with their texts — at least one. */
    _jurisdictions() {
        const { form, busy } = this.state;
        const empty = { key: '', name: {}, required: false, law: {}, enforcementHeading: {}, enforcement: {}, schoolExemption: {} };
        return html`
            <fieldset class="cayu-settings__group">
                <legend class="pf-field__label">${get('settings.country.jurisdictions')}</legend>
                <p class="pf-hint">${get('settings.country.jurisdictionsHint')}</p>
                ${form.jurisdictions.map((law, index) => {
                    const id = `cayu-country-law-${index}`;
                    return html`
                        <div class="cayu-country-settings__entry">
                            ${this._text(id, get('settings.country.fields.lawKey'), law.key, (value) => { law.key = value; },
                                { required: true, maxlength: 40, pattern: '[a-z0-9]+(-[a-z0-9]+)*', hint: get('settings.country.hints.key') })}
                            ${this._perLanguage(`${id}-name`, 'settings.country.fields.lawName', law.name)}
                            <label class="pf-checkbox">
                                <input class="pf-checkbox__input" type="checkbox" .checked="${law.required}"
                                    @change="${(event) => { law.required = event.target.checked; this.triggerViewUpdate(); }}">
                                <span class="pf-checkbox__box" aria-hidden="true"></span>
                                <span class="pf-checkbox__label">${get('settings.country.fields.lawRequired')}</span>
                            </label>
                            ${this._perLanguage(`${id}-law`, 'settings.country.fields.lawText', law.law, { long: true, hint: get('settings.country.hints.lawText', { organisation: '{organisation}' }) })}
                            ${law.required ? html`
                                ${this._perLanguage(`${id}-enforcement-heading`, 'settings.country.fields.enforcementHeading', law.enforcementHeading, { optional: true })}
                                ${this._perLanguage(`${id}-enforcement`, 'settings.country.fields.enforcement', law.enforcement,
                                    { long: true, hint: get('settings.country.hints.enforcement') })}` : ''}
                            ${this._perLanguage(`${id}-school`, 'settings.country.fields.schoolExemption', law.schoolExemption,
                                { long: true, hint: get('settings.country.hints.schoolExemption') })}
                            <div class="pf-section__actions">
                                <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy || form.jurisdictions.length === 1}"
                                    @click="${() => this._remove('jurisdictions', index)}">
                                    ${get('settings.country.removeJurisdiction', { law: inAdminLanguage(law.name) || law.key })}</button>
                            </div>
                        </div>`;
                })}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._add('jurisdictions', empty)}">
                        ${get('settings.country.addJurisdiction')}</button>
                </div>
            </fieldset>`;
    }

    view() {
        const { loading, form, builtIn, chosen, busy, message, error } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-country">${get('settings.country.title')}</h2>`;
        if (loading || !form) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-country">${title}${errorBanner(error)}</section>`;
        }
        const sign = form.signLanguage;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-country">
                ${title}
                <p class="pf-hint">${get('settings.country.intro')}</p>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}

                <div class="cayu-country-settings__take">
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-country-builtin">${get('settings.country.builtIn')}</label>
                        <span class="pf-hint" id="cayu-country-builtin-hint">${get('settings.country.builtInHint')}</span>
                        <select class="pf-input pf-input--select" id="cayu-country-builtin" aria-describedby="cayu-country-builtin-hint"
                            @change="${(event) => { this.state.chosen = event.target.value; }}">
                            ${builtIn.map(country => html`
                                <option value="${country.code}" ?selected="${country.code === chosen}">${this._name(country)}</option>`)}
                        </select>
                    </div>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined" ?disabled="${busy}" @click="${() => this._takeBuiltIn()}">
                            ${get('settings.country.take')}</button>
                    </div>
                </div>

                <form class="cayu-country-settings__form" @submit="${(event) => this._save(event)}">
                    ${this._text('cayu-country-code', get('settings.country.fields.code'), form.code, (value) => { form.code = value; },
                        { required: true, maxlength: 2, pattern: '[A-Za-z]{2}', hint: get('settings.country.hints.code') })}
                    ${this._perLanguage('cayu-country-name', 'settings.country.fields.name', form.name)}

                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.country.phone')}</legend>
                        ${this._text('cayu-country-calling', get('settings.country.fields.countryCode'), form.phone.countryCode,
                            (value) => { form.phone.countryCode = value.trim(); },
                            { required: true, maxlength: 5, pattern: '\\+[1-9][0-9]{0,3}', hint: get('settings.country.hints.countryCode') })}
                        ${this._text('cayu-country-trunk', get('settings.country.fields.trunkPrefix'), form.phone.trunkPrefix,
                            (value) => { form.phone.trunkPrefix = value.trim(); },
                            { maxlength: 2, pattern: '[0-9]{0,2}', hint: get('settings.country.hints.trunkPrefix') })}
                    </fieldset>

                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-country-address">${get('settings.country.fields.addressOrder')}</label>
                        <select class="pf-input pf-input--select" id="cayu-country-address" @change="${(event) => { form.addressOrder = event.target.value; }}">
                            ${ADDRESS_ORDERS.map(order => html`
                                <option value="${order}" ?selected="${form.addressOrder === order}">${get(`settings.country.addressOrders.${order}`)}</option>`)}
                        </select>
                    </div>

                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.country.signLanguage')}</legend>
                        ${this._text('cayu-country-sign', get('settings.country.fields.abbreviation'), sign.abbreviation,
                            (value) => { sign.abbreviation = value; }, { required: true, maxlength: 10, hint: get('settings.country.hints.abbreviation') })}
                        ${this._perLanguage('cayu-country-sign-name', 'settings.country.fields.signName', sign.name)}
                        ${this._perLanguage('cayu-country-sign-slug', 'settings.country.fields.signSlug', sign.slug,
                            { pattern: '[a-z0-9]+(-[a-z0-9]+)*', hint: get('settings.country.hints.signSlug') })}
                    </fieldset>

                    ${this._legalPages()}
                    ${this._jurisdictions()}

                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('common.save')}</button>
                    </div>
                </form>

                <div class="cayu-country-settings__file">
                    <p class="pf-hint" id="cayu-country-file-hint">${get('settings.country.fileHint')}</p>
                    <div class="pf-section__actions">
                        <a class="pf-btn pf-btn--outlined" href="/api/admin/settings/country/file" download aria-describedby="cayu-country-file-hint">
                            ${icon('download')} ${get('settings.country.download')}</a>
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-country-upload">${get('settings.country.upload')}</label>
                        <input class="pf-input" id="cayu-country-upload" type="file" accept=".json,application/json" ?disabled="${busy}"
                            aria-describedby="cayu-country-file-hint" @change="${(event) => this._upload(event)}">
                    </div>
                </div>
            </section>`;
    }
}

customElements.define('cayu-country-settings', CountrySettings);
