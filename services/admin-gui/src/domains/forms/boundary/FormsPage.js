import { html } from '../../../libs/lit-html.js';
import { Router } from '../../../libs/vaadin-router.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { icon } from '../../../shared/icons.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { createContactForm, openForms } from '../control/FormsRequests.js';
import { selectForms } from '../entity/FormsSlice.js';
import { answerCount } from '../entity/FormModel.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';

/**
 * List of forms; a new form starts as a classic contact form. The list lives in the store (entity/FormsSlice.js).
 */
class FormsPage extends BaseElement {
    extractState(state) {
        return { ...state.forms, forms: selectForms(state.forms) };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openForms());
    }

    /** A new contact form, opened at once — where its answers go is chosen there (an address now or later, or an endpoint). */
    async _create() {
        const created = await store.dispatch(createContactForm({
            name: get('forms.defaultName'), recipient: '',
            fieldName: get('forms.defaultFields.name'), fieldEmail: get('forms.defaultFields.email'),
            fieldMessage: get('forms.defaultFields.message'),
        }));
        if (createContactForm.fulfilled.match(created)) {
            Router.go(`/admin/forms/${created.payload}`);
        }
    }

    /** How many fields, and the address the answers go to (or that there is none yet). */
    _summary(form) {
        const count = answerCount(form.definition);
        if (form.recipientEmail) {
            return get('forms.summary', { count, recipient: form.recipientEmail });
        }
        return get('forms.summaryNoRecipient', { count });
    }

    /** How much spam the form held off, or that there was none. */
    _blocked(form) {
        const count = this.state.blocked[form.id];
        if (count) {
            return get('forms.blocked', { count });
        }
        return get('forms.blockedNone');
    }

    _list() {
        const { loading, forms } = this.state;
        if (loading) {
            return spinner();
        }
        if (forms.length === 0) {
            return html`<div class="pf-empty">${get('forms.empty')}</div>`;
        }
        return html`
            <ul class="pf-card cayu-forms__list" role="list">
                ${forms.map(form => html`
                    <li class="cayu-forms__item">
                        <a class="cayu-page-link" href="/admin/forms/${form.id}">${form.name}</a>
                        <span class="cayu-page-address">${this._summary(form)}</span>
                        <span class="cayu-page-address">${this._blocked(form)}</span>
                    </li>`)}
            </ul>`;
    }

    view() {
        return html`
            <div class="pf-page pf-page--narrow">
                ${pageHeader(get('forms.title'), get('forms.subtitle'), html`
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${this.state.creating}"
                        @click="${() => this._create()}">${icon('plus')} ${get('forms.new')}</button>`)}
                ${errorBanner(infoText(this.state.error))}
                ${this._list()}
            </div>
        `;
    }
}

customElements.define('cayu-forms-page', FormsPage);
