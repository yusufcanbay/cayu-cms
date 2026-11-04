import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { inAdminLanguage } from '../../../shared/utils/views.js';
import { loadSite } from '../../pages/control/PageControl.js';
import { loadCountry } from '../../settings/control/SettingsControl.js';
import { loadStatement, saveStatement, statementDue } from '../control/AccessibilityControl.js';

const STATUSES = ['FULL', 'PARTIAL', 'NONE'];
const BARRIER_FIELDS = [['title', 120], ['description', 1000], ['measure', 500], ['schedule', 200], ['alternative', 500]];

/**
 * The accessibility statement (admins): what CaYu cannot know — for whom (the laws of the website's country, see
 * Settings → Country), who is responsible, how accessible, further barriers. Saving makes the page as a draft; the
 * person responsible checks and publishes it.
 */
class StatementSection extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, automatic: [], laws: [], saving: false, written: null, error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        try {
            const [{ statement, automatic }, site, country] = await Promise.all([loadStatement(), loadSite(), loadCountry()]);
            const laws = country.jurisdictions;
            // without a statement yet: the law that asks for none (e.g. a practice, a club), else the first
            const voluntary = laws.find(law => !law.required) ?? laws[0];
            const form = statement ?? { jurisdiction: voluntary.key, organisation: site.name, status: 'PARTIAL', contactName: '',
                phone: '', email: '', school: false, barriers: [] };
            this._set({ loading: false, form: { ...form, barriers: [...(form.barriers ?? [])] }, automatic, laws });
        } catch {
            this._set({ loading: false, error: get('errors.load') });
        }
    }

    async _save(event) {
        event.preventDefault();
        this._set({ saving: true, error: null, written: null });
        try {
            const { statement, automatic } = await saveStatement(this.state.form);
            this._set({ saving: false, form: { ...statement, barriers: [...(statement.barriers ?? [])] }, automatic, written: statement.pageId });
        } catch (err) {
            this._set({ saving: false, error: errorText(err) });
        }
    }

    _change(name, value) {
        this._set({ form: { ...this.state.form, [name]: value } });
    }

    _changeBarrier(index, name, value) {
        const barriers = this.state.form.barriers.map((barrier, at) => at === index ? { ...barrier, [name]: value } : barrier);
        this._change('barriers', barriers);
    }

    view() {
        const { loading, form, error } = this.state;
        if (loading) {
            return spinner();
        }
        if (!form) {
            return errorBanner(error);
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-statement-title">
                <h2 class="pf-section__title" id="cayu-statement-title">${get('accessibility.statement.title')}</h2>
                <p class="pf-hint">${get('accessibility.statement.intro')}</p>
                ${form.reviewed ? html`<p>${get('accessibility.statement.dates', { created: this._date(form.created), reviewed: this._date(form.reviewed) })}</p>` : ''}
                ${statementDue(form.reviewed) ? html`<p class="pf-banner pf-banner--warning" role="status">${get('accessibility.statement.due')}</p>` : ''}
                <form class="cayu-statement" @submit="${(event) => this._save(event)}" novalidate>
                    ${this._choices('jurisdiction', this.state.laws.map(law => law.key),
                        (key) => inAdminLanguage(this.state.laws.find(law => law.key === key).name))}
                    ${this._hasSchoolExemption() ? html`
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" .checked="${form.school}"
                                @change="${(event) => this._change('school', event.target.checked)}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('accessibility.statement.school')}</span>
                        </label>` : ''}
                    ${this._input('organisation', 200, 'organisation', get('accessibility.statement.organisationHint'))}
                    ${this._choices('status', STATUSES, (value) => get(`accessibility.statement.statuses.${value}`), get('accessibility.statement.statusHint'))}
                    <fieldset class="cayu-statement__group">
                        <legend class="pf-field__label">${get('accessibility.statement.contactName')}</legend>
                        <p class="pf-hint" id="cayu-statement-contact-hint">${get('accessibility.statement.contactHint')}</p>
                        ${this._input('contactName', 200, 'contactName')}
                        ${this._input('phone', 30, 'phone', null, 'tel')}
                        ${this._input('email', 254, 'email', null, 'email')}
                    </fieldset>
                    ${this._automatic()}
                    ${this._own()}
                    ${errorBanner(this.state.error)}
                    ${this.state.written ? html`
                        <p class="pf-banner pf-banner--success" role="status">${get('accessibility.statement.written')}
                            <a href="/admin/pages/${this.state.written}">${get('accessibility.statement.open')}</a></p>` : ''}
                    <div class="pf-page__footer-actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${this.state.saving}">
                            ${get(form.pageId ? 'accessibility.statement.update' : 'accessibility.statement.create')}</button>
                    </div>
                </form>
            </section>`;
    }

    /** Whether the chosen law makes an exception for schools (Berlin) — then the statement asks whether this is one. */
    _hasSchoolExemption() {
        const law = this.state.laws.find(candidate => candidate.key === this.state.form.jurisdiction);
        return Object.keys(law?.schoolExemption ?? {}).length > 0;
    }

    _choices(name, values, label, hint = null) {
        const { form, automatic } = this.state;
        const known = automatic.length + form.barriers.length > 0;
        const hintId = hint ? `cayu-statement-${name}-hint` : null;
        return html`
            <fieldset class="cayu-statement__group" aria-describedby="${hintId ?? ''}">
                <legend class="pf-field__label">${get(`accessibility.statement.${name}`)}</legend>
                ${hint ? html`<p class="pf-hint" id="${hintId}">${hint}</p>` : ''}
                <div class="pf-chip-set">
                    ${values.map((value) => {
                        const blocked = name === 'status' && value === 'FULL' && known;
                        return html`
                            <label class="pf-chip ${form[name] === value ? 'pf-chip--selected' : ''} ${blocked ? 'cayu-statement__blocked' : ''}">
                                <input class="pf-visually-hidden" type="radio" name="cayu-statement-${name}" .value="${value}"
                                    .checked="${form[name] === value}" ?disabled="${blocked}" @change="${() => this._change(name, value)}">
                                ${label(value)}
                            </label>`;
                    })}
                </div>
            </fieldset>`;
    }

    _input(name, max, label, hint = null, type = 'text') {
        const id = `cayu-statement-${name}`;
        const described = [hint ? `${id}-hint` : '', ['phone', 'email', 'contactName'].includes(name) ? 'cayu-statement-contact-hint' : '']
            .filter(Boolean).join(' ');
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="${id}">${get(`accessibility.statement.${label}`)}</label>
                ${hint ? html`<span class="pf-hint" id="${id}-hint">${hint}</span>` : ''}
                <input class="pf-input" id="${id}" type="${type}" maxlength="${max}" aria-describedby="${described}"
                    autocomplete="${type === 'email' ? 'email' : type === 'tel' ? 'tel' : 'off'}"
                    .value="${this.state.form[name] ?? ''}" @input="${(event) => this._change(name, event.target.value)}">
            </div>`;
    }

    _automatic() {
        const { automatic } = this.state;
        return html`
            <div class="cayu-statement__group">
                <h3 class="cayu-hints__view">${get('accessibility.statement.automatic')}</h3>
                ${automatic.length === 0 ? html`<p>${get('accessibility.statement.automaticNone')}</p>` : html`
                    <p class="pf-hint">${get('accessibility.statement.automaticHint')}</p>
                    <ul class="cayu-hints">
                        ${automatic.map(barrier => html`
                            <li class="cayu-hints__item"><div class="cayu-hints__text">
                                <p class="cayu-hints__title">${barrier.title}</p>
                                <p class="cayu-hints__why">${barrier.description}</p>
                            </div></li>`)}
                    </ul>`}
            </div>`;
    }

    _own() {
        const { barriers } = this.state.form;
        return html`
            <div class="cayu-statement__group">
                <h3 class="cayu-hints__view">${get('accessibility.statement.own')}</h3>
                <p class="pf-hint">${get('accessibility.statement.ownHint')}</p>
                ${barriers.map((barrier, index) => html`
                    <fieldset class="cayu-statement__barrier">
                        <legend class="pf-field__label">${get('accessibility.statement.barrier', { number: index + 1 })}</legend>
                        ${BARRIER_FIELDS.map(([name, max]) => {
                            const id = `cayu-statement-barrier-${index}-${name}`;
                            const label = get(`accessibility.statement.${name === 'title' ? 'barrierTitle' : name}`);
                            return html`
                                <div class="pf-field">
                                    <label class="pf-field__label" for="${id}">${label}</label>
                                    ${max > 200
                                        ? html`<textarea class="pf-input pf-input--textarea" id="${id}" rows="2" maxlength="${max}"
                                            .value="${barrier[name] ?? ''}" @input="${(event) => this._changeBarrier(index, name, event.target.value)}"></textarea>`
                                        : html`<input class="pf-input" id="${id}" maxlength="${max}" .value="${barrier[name] ?? ''}"
                                            @input="${(event) => this._changeBarrier(index, name, event.target.value)}">`}
                                </div>`;
                        })}
                        <button type="button" class="pf-btn pf-btn--text pf-btn--danger"
                            @click="${() => this._change('barriers', barriers.filter((_, at) => at !== index))}">
                            ${get('accessibility.statement.remove', { number: index + 1 })}</button>
                    </fieldset>`)}
                <button type="button" class="pf-btn pf-btn--tonal"
                    @click="${() => this._change('barriers', [...barriers, { title: '', description: '', measure: '', schedule: '', alternative: '' }])}">
                    ${get('accessibility.statement.add')}</button>
            </div>`;
    }

    _date(iso) {
        return new Intl.DateTimeFormat(document.documentElement.lang || 'de', { dateStyle: 'long' }).format(new Date(iso));
    }
}

customElements.define('cayu-statement', StatementSection);
