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
import { EMAIL_MAX } from '../../../shared/utils/textLimits.js';

/**
 * <cayu-form-settings>: the settings on the right when no field is chosen — of the form (name, recipient, where the
 * answers go, privacy page, texts) or of the step shown (its title, its place). Reads the form builder in the store.
 */
class FormSettings extends BaseElement {
    extractState(state) {
        return { ...state.formBuilder, pages: state.pages.list, site: state.site.site, webhookUrl: state.formDelivery.saved?.webhookUrl ?? null };
    }

    _text(texts) {
        return textIn(texts, this.state.view);
    }

    _changeText(target, key, value) {
        store.dispatch(textChanged({ target, key, value }));
    }

    /** Neither an address nor an endpoint: the answers would go nowhere — saved all the same, but its page does not go online. */
    _recipientMissing() {
        return !this.state.form.recipientEmail?.trim() && !this.state.webhookUrl;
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
                <cayu-input control-id="cayu-fb-name" required maxlength="100" .label="${get('forms.name')}" .hint="${get('forms.nameHint')}"
                    .value="${form.name}" @field-change="${(event) => store.dispatch(formChanged({ key: 'name', value: event.detail.value }))}"></cayu-input>
                <cayu-input control-id="cayu-fb-recipient" type="email" maxlength="${EMAIL_MAX}" .label="${get('forms.recipient')}"
                    .hint="${get('forms.recipientHint')}" .error="${this._recipientMissing() ? get('forms.recipientMissing') : null}"
                    .value="${form.recipientEmail ?? ''}"
                    @field-change="${(event) => store.dispatch(formChanged({ key: 'recipientEmail', value: event.detail.value }))}"></cayu-input>
                <cayu-form-delivery .formId="${form.id}"></cayu-form-delivery>
                <cayu-form-targets .formId="${form.id}"></cayu-form-targets>
                <cayu-select control-id="cayu-fb-privacy" .label="${get('forms.privacyPage')}" .hint="${get('forms.privacyPageHint')}"
                    .value="${definition.consentPageId ?? ''}" .options="${pageOptions(pages, site.defaultLanguage)}"
                    @field-change="${(event) => store.dispatch(privacyPageChosen(event.detail.value))}"></cayu-select>
                <cayu-input control-id="cayu-fb-submit" maxlength="60" .label="${html`${get('forms.submitLabel')} ${viewTag(view)}`}"
                    .value="${this._text(definition.submitLabel)}"
                    @field-change="${(event) => this._changeText({}, 'submitLabel', event.detail.value)}"></cayu-input>
                <cayu-textarea control-id="cayu-fb-success" rows="3" maxlength="500" .label="${html`${get('forms.successMessage')} ${viewTag(view)}`}"
                    .hint="${get('forms.textsHint')}" .value="${this._text(definition.successMessage)}"
                    @field-change="${(event) => this._changeText({}, 'successMessage', event.detail.value)}"></cayu-textarea>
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
                <cayu-input control-id="cayu-fb-step-title" maxlength="120" .label="${html`${get('forms.builder.stepTitle')} ${viewTag(view)}`}"
                    .hint="${get('forms.builder.stepTitleHint')}" .value="${this._text(step.title)}"
                    @field-change="${(event) => this._changeText({ step: step.id }, 'title', event.detail.value)}"></cayu-input>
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
