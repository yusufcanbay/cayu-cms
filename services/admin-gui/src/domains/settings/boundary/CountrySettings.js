import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { languageName } from '../../../shared/utils/views.js';
import { loadBuiltInCountries, loadCountry, loadSite, saveCountry, takeBuiltInCountry, uploadCountry } from '../control/SettingsControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorCode } from '../../../shared/services/Action.js';
import { errorText } from '../../../shared/utils/errorText.js';

const ADDRESS_ORDERS = ['POSTAL_CODE_FIRST', 'CITY_FIRST'];

/**
 * <cayu-country-settings>: what the website takes from its country — phone links that work from abroad, the order of
 * a postal address, dates and times as written in the language of a page and this country (shown as an example).
 * The law, legal pages and the like are up to the people of the website. Filled in here (no file needed), taken from a country that comes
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
        const typed = { ...form, code: form.code.trim().toUpperCase(), name: this._filled(form.name) };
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
        return country.name[this.state.languages[0]] ?? Object.values(country.name)[0] ?? country.code;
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

    /** One field per language of the website, e.g. "Name (Deutsch)". */
    _perLanguage(id, labelKey, texts, extra = {}) {
        return this.state.languages.map((language, index) => this._text(`${id}-${language}`,
            get(labelKey, { language: languageName(language) }), texts[language], (value) => { texts[language] = value; },
            { ...extra, required: index === 0 }));
    }

    /**
     * How the website writes a date and a time in each of its languages in this country — an example, nothing to choose:
     * English in Germany "Wednesday 4 November 2026, 17:00", in the USA "Wednesday, November 4, 2026, 5:00 PM".
     */
    _datesPreview() {
        const code = this.state.form.code.trim().toUpperCase();
        const example = new Date(2026, 10, 4, 17, 0);
        const lines = this.state.languages.map(language => {
            try {
                // the language with the country, unless the language names its region itself (en-GB)
                const locale = new Intl.Locale(language).region ? language : `${language}-${code}`;
                const date = new Intl.DateTimeFormat(locale, { dateStyle: 'full' }).format(example);
                const time = new Intl.DateTimeFormat(locale, { timeStyle: 'short' }).format(example);
                return html`<li><span lang="${language}">${date}, ${time}</span> (${languageName(language)})</li>`;
            } catch {
                // no valid country code yet: no example for it
                return '';
            }
        });
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-country-dates">${get('settings.country.dates')}</span>
                <span class="pf-hint">${get('settings.country.datesHint')}</span>
                <ul class="cayu-country-settings__dates" aria-labelledby="cayu-country-dates">${lines}</ul>
            </div>`;
    }

    view() {
        const { loading, form, builtIn, chosen, busy, message, error } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-country">${get('settings.country.title')}</h2>`;
        if (loading || !form) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-country">${title}${errorBanner(error)}</section>`;
        }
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

                    ${this._datesPreview()}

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
