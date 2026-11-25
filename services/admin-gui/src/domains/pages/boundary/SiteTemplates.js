import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { focusInAdmin } from '../../../shared/utils/focus.js';
import store from '../../../store/Store.js';
import { siteTemplateName } from '../control/PageControl.js';
import { applyChosenTemplate, openSiteTemplates } from '../control/SiteTemplateRequests.js';
import { chosenFromAddress, nameHint } from '../entity/SiteTemplates.js';
import { basicsChanged, templateChosen } from '../entity/SiteTemplatesSlice.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { siteTemplateTile } from './SiteTemplateTile.js';

/**
 * <cayu-site-templates>: on an empty website, "Where would you like to start?" — a whole website per trade (practice,
 * craft business, club …), an own template or an empty one; each can be looked at first (SiteTemplatePreviewPage, which
 * comes back here with {@code ?template=<key>} to take it). A template asks for name, address, phone and mail first and puts them in at
 * once; what is still to be filled in stays offline until it is. The templates and the basics are in the store
 * (siteTemplates); only whether "empty website" was clicked stays here.
 */
class SiteTemplates extends BaseElement {
    extractState(state) {
        return state.siteTemplates;
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        const loaded = await store.dispatch(openSiteTemplates());
        if (loaded.error) {
            return;
        }
        // taken in the preview of the template
        const chosen = chosenFromAddress(this.state.templates, location.search, this.state.available);
        if (chosen) {
            this._choose(chosen);
        }
    }

    _choose(key) {
        store.dispatch(templateChosen(key));
        // the store draws on the next microtask: the field must be there now to get the focus
        this.triggerViewUpdate();
        focusInAdmin(this.querySelector('#cayu-st-name'));
    }

    _apply(event) {
        event.preventDefault();
        store.dispatch(applyChosenTemplate());
    }

    _nameHint(key) {
        const hint = nameHint(key, get);
        return get(hint.key, hint.values);
    }

    _field(name, type, extra = {}) {
        const { basics } = this.state;
        return html`
            <div class="pf-field">
                <label class="pf-field__label" for="cayu-st-${name}">${get(`siteTemplates.fields.${name}`)}</label>
                ${extra.hint ? html`<span class="pf-hint" id="cayu-st-${name}-hint">${extra.hint}</span>` : ''}
                <input class="pf-input" id="cayu-st-${name}" type="${type}" ?required="${extra.required}" maxlength="${extra.maxlength}"
                    autocomplete="${extra.autocomplete ?? 'off'}" aria-describedby="${extra.hint ? `cayu-st-${name}-hint` : nothing}"
                    .value="${basics[name]}" @input="${(event) => store.dispatch(basicsChanged({ name, value: event.target.value }))}">
            </div>`;
    }

    _basics() {
        const { chosen: key, applying: busy, applyError, templates } = this.state;
        const chosen = templates.find(template => template.key === key);
        return html`
            <form class="pf-card pf-section cayu-site-templates__basics" aria-labelledby="cayu-st-basics" @submit="${(event) => this._apply(event)}">
                <h2 class="pf-section__title" id="cayu-st-basics">${get('siteTemplates.basicsTitle', { name: siteTemplateName(chosen, get) })}</h2>
                <p class="pf-hint">${get('siteTemplates.basicsHint')}</p>
                ${errorBanner(infoText(applyError))}
                ${this._field('name', 'text', { required: true, maxlength: 100, autocomplete: 'organization', hint: this._nameHint(key) })}
                ${this._field('street', 'text', { maxlength: 200, autocomplete: 'street-address' })}
                <div class="cayu-site-templates__row">
                    ${this._field('postalCode', 'text', { maxlength: 20, autocomplete: 'postal-code' })}
                    ${this._field('city', 'text', { maxlength: 100, autocomplete: 'address-level2' })}
                </div>
                ${this._field('phone', 'tel', { maxlength: 30, autocomplete: 'tel' })}
                ${this._field('email', 'email', { required: true, maxlength: 254, autocomplete: 'email', hint: get('siteTemplates.hints.email') })}
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" ?disabled="${busy}" @click="${() => store.dispatch(templateChosen(null))}">${get('common.cancel')}</button>
                    <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${busy}">${get(busy ? 'siteTemplates.building' : 'siteTemplates.build')}</button>
                </div>
            </form>`;
    }

    _tile(template) {
        return siteTemplateTile(template, (name) => html`
            <button type="button" class="pf-btn pf-btn--outlined" aria-label="${get('siteTemplates.chooseNamed', { name })}"
                @click="${() => this._choose(template.key)}">${get('siteTemplates.choose')}</button>
            <a class="pf-btn pf-btn--text" href="/admin/site-templates/${template.key}"
                aria-label="${get('siteTemplates.collection.viewNamed', { name })}">${get('siteTemplates.collection.view')}</a>`);
    }

    _dismiss() {
        this._dismissed = true;
        this.triggerViewUpdate();
    }

    view() {
        const { available, templates, chosen } = this.state;
        if (!available || this._dismissed || templates.length === 0) {
            return nothing;
        }
        if (chosen) {
            return this._basics();
        }
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-st-title">
                <h2 class="pf-section__title" id="cayu-st-title">${get('siteTemplates.title')}</h2>
                <p class="pf-hint">${get('siteTemplates.subtitle')}</p>
                <ul class="cayu-site-templates__list" role="list">
                    ${templates.map(template => this._tile(template))}
                </ul>
                <div class="pf-section__actions">
                    <button type="button" class="pf-btn pf-btn--text" @click="${() => this._dismiss()}">${get('siteTemplates.empty')}</button>
                </div>
            </section>`;
    }
}

customElements.define('cayu-site-templates', SiteTemplates);
