import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { languageName } from '../../../shared/utils/views.js';
import { loadCountry, loadCountryChoices, loadSite, loadTimeZones, saveCountry } from '../control/SettingsControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorCode } from '../../../shared/services/Action.js';
import { errorText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Combobox.js';
import { ADDRESS_ORDER } from '../../../shared/contracts.js';

const ADDRESS_ORDERS = Object.values(ADDRESS_ORDER);

/**
 * <cayu-country-settings>: how the website shows what depends on its country — phone links that work from abroad, the
 * order of a postal address, the time zone in which its day changes, dates and times as written in the language of a page and this country
 * (shown as an example). The country is chosen from all countries (search by typing); CaYu fills in what it suggests for it, and
 * anything may be changed. The law, legal pages and the like are up to the people of the website.
 */
class CountrySettings extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, choices: [], timeZones: [], languages: [], busy: false, message: null, error: null, noSuggestion: false };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [country, choices, timeZones, site] = await Promise.all([loadCountry(), loadCountryChoices(), loadTimeZones(), loadSite()]);
            const languages = [site.defaultLanguage, ...site.languages.filter(language => language !== site.defaultLanguage)];
            this._set({ loading: false, form: this._copy(country), choices, timeZones, languages });
        } catch {
            this._set({ loading: false, error: get('errors.generic') });
        }
    }

    /** A copy to edit, so typing changes nothing before it is saved. */
    _copy(country) {
        return { ...country, phone: { ...country.phone } };
    }

    /** The name of a country in the language of the admin ("Deutschland", "Germany"). */
    _name(code) {
        try {
            return new Intl.DisplayNames([document.documentElement.lang || 'de'], { type: 'region' }).of(code) ?? code;
        } catch {
            // a code the browser does not know: shown as it is
            return code;
        }
    }

    /** Another country: what CaYu suggests for it — or empty fields where it has nothing to suggest. */
    _choose(code) {
        const choice = this.state.choices.find(candidate => candidate.code === code);
        const suggestion = choice?.suggestion;
        // without a suggestion: the main time zone of the country all the same, or the one chosen until now
        const timeZone = choice?.timeZones?.[0] ?? this.state.form.timeZone;
        const empty = { code, phone: { countryCode: '', trunkPrefix: '' }, addressOrder: ADDRESS_ORDER.POSTAL_CODE_FIRST, timeZone };
        const form = suggestion ? this._copy(suggestion) : empty;
        this._set({ form, noSuggestion: !suggestion, message: null, error: null });
    }

    async _save(event) {
        event.preventDefault();
        const { form } = this.state;
        const typed = { ...form, phone: { countryCode: form.phone.countryCode.trim(), trunkPrefix: form.phone.trunkPrefix.trim() } };
        this._set({ busy: true, message: null, error: null });
        try {
            const saved = await saveCountry(typed);
            this._set({ busy: false, form: this._copy(saved), noSuggestion: false, message: get('settings.country.saved', { country: this._name(saved.code) }) });
        } catch (err) {
            this._set({ busy: false, error: this._explained(err) });
        }
    }

    /** A mistake in a field names it with its label, not with its name in the data. */
    _explained(err) {
        const field = err?.response?.data?.details?.field;
        if (errorCode(err) === 'country.invalid' && field) {
            const [part] = field.split('.');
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

    /** The time zones of the chosen country first (marked), then all others — "America/New_York" shown as "America/New York". */
    _timeZoneOptions() {
        const own = this.state.choices.find(candidate => candidate.code === this.state.form.code)?.timeZones ?? [];
        const option = (zone, sublabel) => ({ value: zone, label: zone.replaceAll('_', ' '), sublabel });
        const others = this.state.timeZones.filter(zone => !own.includes(zone));
        return [...own.map(zone => option(zone, get('settings.country.zoneOfCountry', { country: this._name(this.state.form.code) }))),
            ...others.map(zone => option(zone, undefined))];
    }

    /** The time there now — to see at a glance that the zone is the right one. */
    _timeNow(zone) {
        try {
            return new Intl.DateTimeFormat(document.documentElement.lang || 'de', { timeStyle: 'short', timeZone: zone }).format(new Date());
        } catch {
            // a zone the browser does not know: no time shown
            return null;
        }
    }

    _timeZoneField() {
        const { form, choices } = this.state;
        const several = (choices.find(candidate => candidate.code === form.code)?.timeZones ?? []).length > 1;
        const now = this._timeNow(form.timeZone);
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-country-zone-label">${get('settings.country.fields.timeZone')}</span>
                <span class="pf-hint" id="cayu-country-zone-hint">${get(several ? 'settings.country.hints.timeZoneSeveral' : 'settings.country.hints.timeZone')}</span>
                <cayu-combobox .options="${this._timeZoneOptions()}" .value="${form.timeZone}" .label="${get('settings.country.fields.timeZone')}"
                    .describedBy="${'cayu-country-zone-hint cayu-country-zone-now'}" .emptyText="${get('settings.country.noZone')}"
                    @combobox-change="${(event) => this._set({ form: { ...form, timeZone: event.detail.value } })}"></cayu-combobox>
                <span class="pf-hint" id="cayu-country-zone-now">${now ? get('settings.country.timeNow', { time: now }) : ''}</span>
            </div>`;
    }

    /**
     * How the website writes a date and a time in each of its languages in this country — an example, nothing to choose:
     * English in Germany "Wednesday 4 November 2026, 17:00", in the USA "Wednesday, November 4, 2026, 5:00 PM".
     */
    _datesPreview() {
        const code = this.state.form.code;
        const example = new Date(2026, 10, 4, 17, 0);
        const lines = this.state.languages.map(language => {
            try {
                // the language with the country, unless the language names its region itself (en-GB)
                const locale = new Intl.Locale(language).region ? language : `${language}-${code}`;
                const date = new Intl.DateTimeFormat(locale, { dateStyle: 'full' }).format(example);
                const time = new Intl.DateTimeFormat(locale, { timeStyle: 'short' }).format(example);
                return html`<li><span lang="${language}">${date}, ${time}</span> (${languageName(language)})</li>`;
            } catch {
                // a language or country the browser does not know: no example for it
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
        const { loading, form, choices, busy, message, error, noSuggestion } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-country">${get('settings.country.title')}</h2>`;
        if (loading || !form) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-country">${title}${errorBanner(error)}</section>`;
        }
        const options = choices.map(choice => ({ value: choice.code, label: this._name(choice.code) }))
            .sort((first, second) => first.label.localeCompare(second.label, document.documentElement.lang || 'de'));
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-country">
                ${title}
                <p class="pf-hint">${get('settings.country.intro')}</p>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(error)}

                <form class="cayu-country-settings__form" @submit="${(event) => this._save(event)}">
                    <div class="pf-field">
                        <span class="pf-field__label" id="cayu-country-choice-label">${get('settings.country.fields.code')}</span>
                        <span class="pf-hint" id="cayu-country-choice-hint">${get('settings.country.hints.code')}</span>
                        <cayu-combobox .options="${options}" .value="${form.code}" .label="${get('settings.country.fields.code')}"
                            .describedBy="${'cayu-country-choice-hint'}" .emptyText="${get('settings.country.noMatch')}"
                            @combobox-change="${(event) => this._choose(event.detail.value)}"></cayu-combobox>
                    </div>
                    ${noSuggestion ? html`<p class="pf-banner pf-banner--info" role="status">${get('settings.country.noSuggestion')}</p>` : ''}

                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.country.phone')}</legend>
                        ${this._text('cayu-country-calling', get('settings.country.fields.countryCode'), form.phone.countryCode,
                            (value) => { form.phone.countryCode = value; },
                            { required: true, maxlength: 5, pattern: '\\+[1-9][0-9]{0,3}', hint: get('settings.country.hints.countryCode') })}
                        ${this._text('cayu-country-trunk', get('settings.country.fields.trunkPrefix'), form.phone.trunkPrefix,
                            (value) => { form.phone.trunkPrefix = value; },
                            { maxlength: 2, pattern: '[0-9]{0,2}', hint: get('settings.country.hints.trunkPrefix') })}
                    </fieldset>

                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-country-address">${get('settings.country.fields.addressOrder')}</label>
                        <select class="pf-input pf-input--select" id="cayu-country-address" @change="${(event) => { form.addressOrder = event.target.value; }}">
                            ${ADDRESS_ORDERS.map(order => html`
                                <option value="${order}" ?selected="${form.addressOrder === order}">${get(`settings.country.addressOrders.${order}`)}</option>`)}
                        </select>
                    </div>

                    ${this._timeZoneField()}

                    ${this._datesPreview()}

                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get('common.save')}</button>
                    </div>
                </form>
            </section>`;
    }
}

customElements.define('cayu-country-settings', CountrySettings);
