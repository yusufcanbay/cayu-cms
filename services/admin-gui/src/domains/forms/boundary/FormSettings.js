import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import store from '../../../store/Store.js';
import { removeForm } from '../control/FormBuilderRequests.js';
import { STEP, activeStep, anyText, textIn } from '../entity/FormBuilder.js';
import { formChanged, privacyPageChosen, stepMoved, stepRemoved, textChanged } from '../entity/FormBuilderSlice.js';
import { pageOptions, viewTag } from './BuilderParts.js';
import './FormDelivery.js';
import './FormTargets.js';

/**
 * <cayu-form-settings>: the settings on the right when no field is chosen — of the form (name, recipient, where the
 * answers go, privacy page, texts) or of the step shown (its title, its place). Reads the form builder in the store.
 */
class FormSettings extends BaseElement {
    extractState(state) {
        return { ...state.formBuilder, pages: state.pages.list, site: state.site.site };
    }

    _text(texts) {
        return textIn(texts, this.state.view);
    }

    _changeText(target, key, value) {
        store.dispatch(textChanged({ target, key, value }));
    }

    async _deleteForm() {
        if (!await confirmDialog({ title: get('forms.deleteTitle'), text: get('forms.deleteText', { name: this.state.form.name }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            return;
        }
        const removed = await store.dispatch(removeForm());
        if (!removed.error) {
            location.assign('/admin/forms');
        }
    }

    async _deleteStep(step) {
        const title = anyText(step.title, this.state.view) || get('forms.builder.untitledStep');
        if (await confirmDialog({ title: get('forms.builder.deleteStepTitle'), text: get('forms.builder.deleteStepText', { title }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            store.dispatch(stepRemoved());
        }
    }

    _form() {
        const { form, pages, site, view } = this.state;
        const definition = form.definition;
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header"><h2 tabindex="-1">${get('forms.builder.formSettings')}</h2></div>
                <div class="pf-label">
                    <label for="cayu-fb-name">${get('forms.name')}</label>
                    <input id="cayu-fb-name" class="pf-input" required maxlength="100" aria-describedby="cayu-fb-name-hint" .value="${form.name}"
                        @input="${(event) => store.dispatch(formChanged({ key: 'name', value: event.target.value }))}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-name-hint">${get('forms.nameHint')}</span>
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-recipient">${get('forms.recipient')}</label>
                    <input id="cayu-fb-recipient" class="pf-input" type="email" required maxlength="254" aria-describedby="cayu-fb-recipient-hint"
                        .value="${form.recipientEmail}" @input="${(event) => store.dispatch(formChanged({ key: 'recipientEmail', value: event.target.value }))}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-recipient-hint">${get('forms.recipientHint')}</span>
                </div>
                <cayu-form-delivery .formId="${form.id}"></cayu-form-delivery>
                <cayu-form-targets .formId="${form.id}"></cayu-form-targets>
                <div class="pf-label">
                    <label for="cayu-fb-privacy">${get('forms.privacyPage')}</label>
                    <select id="cayu-fb-privacy" class="pf-input pf-input--select" aria-describedby="cayu-fb-privacy-hint"
                        @change="${(event) => store.dispatch(privacyPageChosen(event.target.value))}">
                        ${pageOptions(pages, definition.consentPageId, site.defaultLanguage)}
                    </select>
                    <span class="pf-hint pf-hint--small" id="cayu-fb-privacy-hint">${get('forms.privacyPageHint')}</span>
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-submit">${get('forms.submitLabel')} ${viewTag(view)}</label>
                    <input id="cayu-fb-submit" class="pf-input" maxlength="60" .value="${this._text(definition.submitLabel)}"
                        @input="${(event) => this._changeText({}, 'submitLabel', event.target.value)}">
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-success">${get('forms.successMessage')} ${viewTag(view)}</label>
                    <textarea id="cayu-fb-success" class="pf-input pf-input--textarea" rows="3" maxlength="500" aria-describedby="cayu-fb-texts-hint"
                        .value="${this._text(definition.successMessage)}"
                        @input="${(event) => this._changeText({}, 'successMessage', event.target.value)}"></textarea>
                    <span class="pf-hint pf-hint--small" id="cayu-fb-texts-hint">${get('forms.textsHint')}</span>
                </div>
                <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._deleteForm()}">
                    ${icon('trash', 18)} ${get('forms.builder.deleteForm')}
                </button>
            </div>`;
    }

    _step() {
        const { form, activeStepId, view } = this.state;
        const definition = form.definition;
        const step = activeStep(definition, activeStepId);
        const index = definition.steps.indexOf(step);
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header"><h2 tabindex="-1">${get('forms.builder.step')}</h2></div>
                <div class="pf-label">
                    <label for="cayu-fb-step-title">${get('forms.builder.stepTitle')} ${viewTag(view)}</label>
                    <input id="cayu-fb-step-title" class="pf-input" maxlength="120" aria-describedby="cayu-fb-step-hint" .value="${this._text(step.title)}"
                        @input="${(event) => this._changeText({ step: step.id }, 'title', event.target.value)}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-step-hint">${get('forms.builder.stepTitleHint')}</span>
                </div>
                ${definition.steps.length > 1 ? html`
                    <div class="pf-field-editor__actions">
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === 0}"
                            @click="${() => store.dispatch(stepMoved({ from: index, to: index - 1 }))}">${icon('arrow-left', 18)} ${get('forms.builder.stepEarlier')}</button>
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === definition.steps.length - 1}"
                            @click="${() => store.dispatch(stepMoved({ from: index, to: index + 1 }))}">${get('forms.builder.stepLater')} ${icon('arrow-right', 18)}</button>
                    </div>
                    <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._deleteStep(step)}">
                        ${icon('trash', 18)} ${get('forms.builder.deleteStep')}
                    </button>` : html`<p class="pf-hint pf-hint--small">${get('forms.builder.oneStepHint')}</p>`}
            </div>`;
    }

    view() {
        if (!this.state.form) {
            return '';
        }
        return this.state.selected === STEP ? this._step() : this._form();
    }
}

customElements.define('cayu-form-settings', FormSettings);
