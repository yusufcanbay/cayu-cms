import { html, nothing, render } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import { errorCode } from '../../../shared/services/Action.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';
import { applySiteTemplate, loadSiteTemplates } from '../control/PageControl.js';

/**
 * <cayu-site-templates>: on an empty website, "Where would you like to start?" — a whole website per trade (practice,
 * craft business, club …) or an empty one. A template asks for name, address, phone and mail first and puts them in at
 * once; what is still to be filled in stays offline until it is. Fires "applied" with the result.
 */
class SiteTemplates extends HTMLElement {
    constructor() {
        super();
        this._state = { available: false, templates: [], chosen: null, form: null, busy: false, error: null, dismissed: false };
    }

    connectedCallback() {
        this._draw();
        this._load();
    }

    async _load() {
        try {
            const { available, templates } = await loadSiteTemplates();
            this._set({ available, templates });
        } catch {
            this._set({ available: false });
        }
    }

    _set(changes) {
        Object.assign(this._state, changes);
        this._draw();
    }

    _choose(template) {
        this._set({ chosen: template, error: null, form: { name: '', street: '', postalCode: '', city: '', phone: '', email: '' } });
        focusInAdmin(this.querySelector('#cayu-st-name'));
    }

    async _apply(e) {
        e.preventDefault();
        const { chosen, form } = this._state;
        const basics = Object.fromEntries(Object.entries(form).map(([key, value]) => [key, value.trim()]));
        this._set({ busy: true, error: null });
        try {
            const applied = await applySiteTemplate(chosen.key, basics);
            this._set({ busy: false, available: false, chosen: null });
            this.dispatchEvent(new CustomEvent('applied', { detail: applied, bubbles: true }));
        } catch (err) {
            const code = errorCode(err);
            const text = code ? get(`errors.${code}`) : '';
            this._set({ busy: false, error: text && !text.startsWith('[') ? text : get('siteTemplates.invalid') });
        }
    }

    _field(name, type, extra = {}) {
        const { form } = this._state;
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-st-${name}">${get(`siteTemplates.fields.${name}`)}</label>
                ${extra.hint ? html`<span class="pf-field__hint" id="cayu-st-${name}-hint">${extra.hint}</span>` : ''}
                <input class="pf-input" id="cayu-st-${name}" type="${type}" ?required="${extra.required}" maxlength="${extra.maxlength}"
                    autocomplete="${extra.autocomplete ?? 'off'}" aria-describedby="${extra.hint ? `cayu-st-${name}-hint` : nothing}"
                    .value="${form[name]}" @input="${(e) => { form[name] = e.target.value; }}">
            </div>`;
    }

    _basics() {
        const { chosen, busy, error } = this._state;
        return html`
            <form class="pf-card pf-section cayu-site-templates__basics" aria-labelledby="cayu-st-basics" @submit="${(e) => this._apply(e)}">
                <h2 class="pf-section__title" id="cayu-st-basics">${get('siteTemplates.basicsTitle', { name: get(`siteTemplates.items.${chosen.key}.name`) })}</h2>
                <p class="pf-section__subtitle">${get('siteTemplates.basicsHint')}</p>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${this._field('name', 'text', { required: true, maxlength: 100, autocomplete: 'organization', hint: get('siteTemplates.hints.name') })}
                ${this._field('street', 'text', { maxlength: 200, autocomplete: 'street-address' })}
                <div class="cayu-site-templates__row">
                    ${this._field('postalCode', 'text', { maxlength: 20, autocomplete: 'postal-code' })}
                    ${this._field('city', 'text', { maxlength: 100, autocomplete: 'address-level2' })}
                </div>
                ${this._field('phone', 'tel', { maxlength: 30, autocomplete: 'tel' })}
                ${this._field('email', 'email', { required: true, maxlength: 254, autocomplete: 'email', hint: get('siteTemplates.hints.email') })}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${() => this._set({ chosen: null })}">${get('common.cancel')}</button>
                    <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get(busy ? 'siteTemplates.building' : 'siteTemplates.build')}</button>
                </div>
            </form>`;
    }

    _draw() {
        const { available, templates, chosen, dismissed } = this._state;
        if (!available || dismissed || templates.length === 0) {
            render(nothing, this);
            return;
        }
        if (chosen) {
            render(this._basics(), this);
            return;
        }
        render(html`
            <section class="pf-card pf-section" aria-labelledby="cayu-st-title">
                <h2 class="pf-section__title" id="cayu-st-title">${get('siteTemplates.title')}</h2>
                <p class="pf-section__subtitle">${get('siteTemplates.subtitle')}</p>
                <ul class="cayu-site-templates__list" role="list">
                    ${templates.map(template => html`
                        <li class="cayu-site-templates__item">
                            <img class="cayu-site-templates__photo" src="/api/admin/site-templates/${template.key}/photo" alt="" loading="lazy">
                            <h3 class="cayu-site-templates__name">${get(`siteTemplates.items.${template.key}.name`)}</h3>
                            <p class="cayu-site-templates__text">${get(`siteTemplates.items.${template.key}.description`)}</p>
                            <button type="button" class="pf-btn pf-btn--outlined"
                                aria-label="${get('siteTemplates.chooseNamed', { name: get(`siteTemplates.items.${template.key}.name`) })}"
                                @click="${() => this._choose(template)}">${get('siteTemplates.choose')}</button>
                        </li>`)}
                </ul>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" @click="${() => this._set({ dismissed: true })}">${get('siteTemplates.empty')}</button>
                </div>
            </section>`, this);
    }
}

customElements.define('cayu-site-templates', SiteTemplates);
