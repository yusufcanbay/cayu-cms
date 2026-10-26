import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { promptDialog } from '../../../shared/components/PromptDialog.js';
import { loadSite } from '../../pages/control/PageControl.js';
import { contactForm, createForm, loadForms } from '../control/FormControl.js';
import { answerCount } from '../control/FormModel.js';

/**
 * List of forms; a new form starts as a classic contact form.
 */
class FormsPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, forms: [], error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        loadForms().then(forms => this._set({ loading: false, forms }));
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _create() {
        const recipient = await promptDialog({
            title: get('forms.new'), label: get('forms.recipient'), hint: get('forms.recipientHint'), confirmLabel: get('forms.create'),
        });
        if (!recipient) {
            return;
        }
        const site = await loadSite();
        try {
            const form = await createForm(contactForm(site.defaultLanguage, {
                name: get('forms.defaultName'), recipient,
                fieldName: get('forms.defaultFields.name'), fieldEmail: get('forms.defaultFields.email'),
                fieldMessage: get('forms.defaultFields.message'),
            }));
            location.assign(`/admin/forms/${form.id}`);
        } catch {
            this._set({ error: get('forms.recipientInvalid') });
        }
    }

    view() {
        const { loading, forms, error } = this.state;
        return html`
            <div class="pf-page pf-page--narrow">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('forms.title')}</h1>
                        <p class="pf-page__subtitle">${get('forms.subtitle')}</p>
                    </div>
                    <div class="pf-page__actions">
                        <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._create()}">${icon('plus')} ${get('forms.new')}</button>
                    </div>
                </div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}
                ${loading ? html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`
                    : forms.length === 0 ? html`<div class="pf-empty">${get('forms.empty')}</div>`
                    : html`
                        <ul class="pf-card cayu-forms__list" role="list">
                            ${forms.map(form => html`
                                <li class="cayu-forms__item">
                                    <a class="cayu-page-link" href="/admin/forms/${form.id}">${form.name}</a>
                                    <span class="cayu-page-address">${get('forms.summary', { count: answerCount(form.definition), recipient: form.recipientEmail })}</span>
                                </li>`)}
                        </ul>`}
            </div>
        `;
    }
}

customElements.define('cayu-forms-page', FormsPage);
