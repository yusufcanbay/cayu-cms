import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { languageName } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import '../../../shared/components/Combobox.js';
import '../../../shared/components/Field/CayuInput.js';
import '../../../shared/components/Field/CayuSelect.js';
import { openCountry, saveCountryDraft } from '../control/CountryRequests.js';
import { countryChosen, countryDraftChanged, phoneChanged } from '../entity/CountrySlice.js';
import { zonesOfCountry } from '../entity/CountryDraft.js';
import { ADDRESS_ORDER } from '../../../shared/contracts.js';

const ADDRESS_ORDERS = Object.values(ADDRESS_ORDER);

/**
 * <cayu-country-settings>: how the website shows what depends on its country — phone links that work from abroad, the
 * order of a postal address, the time zone in which its day changes, dates and times as written in the language of a page and this country
 * (shown as an example). The country is chosen from all countries (search by typing); CaYu fills in what it suggests for it, and
 * anything may be changed. The law, legal pages and the like are up to the people of the website. The state lives in the store
 * (entity/CountrySlice.js).
 */
class CountrySettings extends BaseElement {
    extractState(state) {
        return state.country;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openCountry());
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

    _save(event) {
        event.preventDefault();
        store.dispatch(saveCountryDraft());
    }

    /** A mistake in a field names it with its label, not with its name in the data. */
    _explained(info) {
        const field = info?.details?.field;
        if (info?.code === 'country.invalid' && field) {
            const [part] = field.split('.');
            const label = get(`settings.country.fieldNames.${part}`);
            let named = label;
            if (label.startsWith('[')) {
                named = field;
            }
            return get('settings.country.invalidField', { field: named });
        }
        return infoText(info);
    }

    _phone(part, extra) {
        const phone = this.state.draft.phone;
        return html`
            <cayu-input control-id="cayu-country-${extra.id}" autocomplete="off" ?required="${extra.required}" .maxlength="${extra.maxlength}"
                .pattern="${extra.pattern}" .label="${get(`settings.country.fields.${part}`)}" .hint="${get(`settings.country.hints.${part}`)}"
                .value="${phone[part] ?? ''}" @field-change="${(event) => store.dispatch(phoneChanged({ [part]: event.detail.value }))}"></cayu-input>`;
    }

    /** The time zones of the chosen country first (marked), then all others — "America/New_York" shown as "America/New York". */
    _timeZoneOptions() {
        const own = zonesOfCountry(this.state.choices, this.state.draft.code);
        const option = (zone, sublabel) => ({ value: zone, label: zone.replaceAll('_', ' '), sublabel });
        const others = this.state.timeZones.filter(zone => !own.includes(zone));
        return [...own.map(zone => option(zone, get('settings.country.zoneOfCountry', { country: this._name(this.state.draft.code) }))),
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
        const { draft: form, choices } = this.state;
        const several = zonesOfCountry(choices, form.code).length > 1;
        const now = this._timeNow(form.timeZone);
        return html`
            <div class="pf-field">
                <span class="pf-field__label" id="cayu-country-zone-label">${get('settings.country.fields.timeZone')}</span>
                <span class="pf-hint" id="cayu-country-zone-hint">${get(several ? 'settings.country.hints.timeZoneSeveral' : 'settings.country.hints.timeZone')}</span>
                <cayu-combobox .options="${this._timeZoneOptions()}" .value="${form.timeZone}" .label="${get('settings.country.fields.timeZone')}"
                    .describedBy="${'cayu-country-zone-hint cayu-country-zone-now'}" .emptyText="${get('settings.country.noZone')}"
                    @combobox-change="${(event) => store.dispatch(countryDraftChanged({ timeZone: event.detail.value }))}"></cayu-combobox>
                <span class="pf-hint" id="cayu-country-zone-now">${now ? get('settings.country.timeNow', { time: now }) : ''}</span>
            </div>`;
    }

    /**
     * How the website writes a date and a time in each of its languages in this country — an example, nothing to choose:
     * English in Germany "Wednesday 4 November 2026, 17:00", in the USA "Wednesday, November 4, 2026, 5:00 PM".
     */
    _datesPreview() {
        const code = this.state.draft.code;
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
        const { loading, draft: form, choices, busy, savedCode, error, noSuggestion } = this.state;
        const title = html`<h2 class="pf-section__title" id="cayu-settings-country">${get('settings.country.title')}</h2>`;
        if (loading || !form) {
            return html`<section class="pf-card pf-section" aria-labelledby="cayu-settings-country">${title}${errorBanner(infoText(error))}</section>`;
        }
        const options = choices.map(choice => ({ value: choice.code, label: this._name(choice.code) }))
            .sort((first, second) => first.label.localeCompare(second.label, document.documentElement.lang || 'de'));
        let message = null;
        if (savedCode) {
            message = get('settings.country.saved', { country: this._name(savedCode) });
        }
        const orders = ADDRESS_ORDERS.map(order => ({ value: order, label: get(`settings.country.addressOrders.${order}`) }));
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-country">
                ${title}
                <p class="pf-hint">${get('settings.country.intro')}</p>
                <cayu-notice .message="${message}"></cayu-notice>
                ${errorBanner(this._explained(error))}

                <form class="cayu-country-settings__form" @submit="${(event) => this._save(event)}">
                    <div class="pf-field">
                        <span class="pf-field__label" id="cayu-country-choice-label">${get('settings.country.fields.code')}</span>
                        <span class="pf-hint" id="cayu-country-choice-hint">${get('settings.country.hints.code')}</span>
                        <cayu-combobox .options="${options}" .value="${form.code}" .label="${get('settings.country.fields.code')}"
                            .describedBy="${'cayu-country-choice-hint'}" .emptyText="${get('settings.country.noMatch')}"
                            @combobox-change="${(event) => store.dispatch(countryChosen(event.detail.value))}"></cayu-combobox>
                    </div>
                    ${noSuggestion ? html`<p class="pf-banner pf-banner--info" role="status">${get('settings.country.noSuggestion')}</p>` : ''}

                    <fieldset class="cayu-settings__group">
                        <legend class="pf-field__label">${get('settings.country.phone')}</legend>
                        ${this._phone('countryCode', { id: 'calling', required: true, maxlength: 5, pattern: '\\+[1-9][0-9]{0,3}' })}
                        ${this._phone('trunkPrefix', { id: 'trunk', maxlength: 2, pattern: '[0-9]{0,2}' })}
                    </fieldset>

                    <cayu-select control-id="cayu-country-address" .label="${get('settings.country.fields.addressOrder')}" .value="${form.addressOrder}"
                        .options="${orders}" @field-change="${(event) => store.dispatch(countryDraftChanged({ addressOrder: event.detail.value }))}"></cayu-select>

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
