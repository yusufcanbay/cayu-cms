import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { FIELD_TYPE } from '../../../shared/contracts.js';
import { STEP, activeStep, anyText, conditionLabel, textIn } from '../entity/FormBuilder.js';
import { fieldMoved, partChosen } from '../entity/FormBuilderSlice.js';
import { hasConsent } from '../entity/FormModel.js';

/** Up to this many answers a choice shows as buttons on the website, more as a list (as the theme does). */
const MAX_TOGGLES = 4;

/** Fields drawn as a box with their label beside it. */
const CHECKS = [FIELD_TYPE.CHECKBOX, FIELD_TYPE.CONSENT];

/**
 * <cayu-form-preview>: the step shown, as the form will look on the website; a click chooses a field or the step for
 * the settings, fields move by dragging. Reads the form builder in the store; only the drag in progress stays here.
 */
class FormPreview extends BaseElement {
    extractState(state) {
        return state.formBuilder;
    }

    _text(texts) {
        return textIn(texts, this.state.view);
    }

    _anyText(texts) {
        return anyText(texts, this.state.view);
    }

    _dragStart(index, event) {
        this._dragged = index;
        event.dataTransfer.effectAllowed = 'move';
        event.dataTransfer.setData('text/plain', `field:${index}`);
    }

    _dragOver(event) {
        if (this._dragged !== undefined) {
            event.preventDefault();
            event.dataTransfer.dropEffect = 'move';
        }
    }

    _drop(index, event) {
        if (this._dragged === undefined) {
            return;
        }
        event.preventDefault();
        const from = this._dragged;
        this._dragged = undefined;
        const stepId = activeStep(this.state.form.definition, this.state.activeStepId).id;
        store.dispatch(fieldMoved({ stepId, from, to: index }));
    }

    _conditionLabel(field) {
        const label = conditionLabel(this.state.form.definition, field, this.state.view);
        return get(label.key, label.values);
    }

    _input(field) {
        switch (field.type) {
            case FIELD_TYPE.NOTE:
                // as plain text: the preview field is a button, lists and links do not belong inside
                return html`<span class="pf-preview-label">${this._plain(this._anyText(field.label))}</span>`;
            case FIELD_TYPE.TEXTAREA:
                return html`<span class="pf-form-input pf-form-textarea"></span>`;
            case FIELD_TYPE.CHECKBOX:
                return html`<span class="pf-form-check"><span class="pf-form-check__box"></span>${this._anyText(field.label)}${field.required
                    ? html`<span class="pf-form-required"> *</span>` : ''}</span>`;
            case FIELD_TYPE.CONSENT:
                // without a label of its own: the sentence the website says
                return html`<span class="pf-form-check"><span class="pf-form-check__box"></span>${this._anyText(field.label)
                    || get('forms.builder.consentPreview')}<span class="pf-form-required"> *</span></span>`;
            case FIELD_TYPE.SELECT:
                if ((field.options?.length ?? 0) <= MAX_TOGGLES) {
                    return html`<span class="pf-form-toggle-group">${(field.options ?? []).map(option => html`
                        <span class="pf-form-toggle">${this._anyText(option.label) || '…'}</span>`)}</span>`;
                }
                return html`<span class="pf-form-input">${get('forms.builder.selectPlaceholder')}</span>`;
            case FIELD_TYPE.DATE:
                return html`<span class="pf-form-input">${get('forms.builder.datePattern')}</span>`;
            case FIELD_TYPE.TEXT:
            case FIELD_TYPE.EMAIL:
            case FIELD_TYPE.PHONE:
            case FIELD_TYPE.NUMBER:
                return html`<span class="pf-form-input"></span>`;
        }
    }

    /**
     * Formatted text as plain text with its line breaks and bullets (shown with white-space: pre-line). Read in a document of its own, where
     * nothing is loaded or run.
     */
    _plain(htmlText) {
        const lines = htmlText.replace(/<li[^>]*>/g, '• ').replace(/<\/(p|li)>|<br\s*\/?>/g, '\n');
        return new DOMParser().parseFromString(lines, 'text/html').body.textContent.trim();
    }

    /** The help text below the label, as plain text like a note. */
    _hint(field) {
        const hint = field.type === FIELD_TYPE.NOTE ? '' : this._plain(this._anyText(field.hint));
        return hint ? html`<span class="pf-preview-label pf-preview-hint">${hint}</span>` : '';
    }

    _field(field, index) {
        const { selected } = this.state;
        const label = this._anyText(field.label);
        return html`
            <li class="pf-preview-field ${field.id === selected ? 'pf-preview-field--selected' : ''}"
                @dragover="${(event) => this._dragOver(event)}" @drop="${(event) => this._drop(index, event)}">
                <span class="pf-preview-field__drag" draggable="true" title="${get('forms.builder.dragToSort')}" aria-hidden="true"
                    @dragstart="${(event) => this._dragStart(index, event)}">${icon('grip-vertical', 20)}</span>
                <button type="button" class="pf-preview-field__body" aria-pressed="${field.id === selected}"
                    @click="${() => store.dispatch(partChosen(field.id))}">
                    ${field.condition ? html`<span class="pf-preview-condition">${this._conditionLabel(field)}</span>` : ''}
                    ${!CHECKS.includes(field.type) && field.type !== FIELD_TYPE.NOTE ? html`
                        <span class="pf-form-label ${this._text(field.label) ? '' : 'pf-form-label--other-language'}">
                            ${label || get(`forms.types.${field.type}`)}${field.required ? html`<span class="pf-form-required"> *</span>` : ''}
                        </span>` : ''}
                    ${!CHECKS.includes(field.type) ? this._hint(field) : ''}
                    ${this._input(field)}
                    ${CHECKS.includes(field.type) ? this._hint(field) : ''}
                </button>
            </li>`;
    }

    view() {
        const { form, selected, activeStepId } = this.state;
        if (!form) {
            return '';
        }
        const definition = form.definition;
        const step = activeStep(definition, activeStepId);
        const stepIndex = definition.steps.indexOf(step) + 1;
        return html`
            <div class="pf-tablet-frame">
                ${definition.steps.length > 1 ? html`
                    <div class="pf-form-progress">
                        ${get('forms.builder.stepProgress', { index: stepIndex, total: definition.steps.length })}
                        <progress class="pf-progress" value="${stepIndex}" max="${definition.steps.length}"></progress>
                    </div>` : ''}
                <button type="button" class="pf-form-step-title ${selected === STEP ? 'pf-form-step-title--selected' : ''}"
                    aria-pressed="${selected === STEP}" @click="${() => store.dispatch(partChosen(STEP))}">
                    ${this._anyText(step.title) || get('forms.builder.stepTitlePlaceholder')}
                    <span class="pf-form-step-title__hint">${icon('pencil', 18)}</span>
                </button>
                <ol class="pf-wysiwyg__field-list" role="list" aria-label="${get('forms.builder.fieldsOfStep')}">
                    ${step.fields.map((field, index) => this._field(field, index))}
                </ol>
                ${!step.fields.length ? html`<div class="pf-preview-empty">${get('forms.builder.noFields')}</div>` : ''}
                ${stepIndex === definition.steps.length ? html`
                    <div class="pf-preview-end">
                        <span class="pf-preview-submit">${this._anyText(definition.submitLabel) || get('forms.builder.submitDefault')}</span>
                        ${hasConsent(definition) ? '' : html`<span class="pf-hint pf-hint--small">${get('forms.builder.consentMissing')}</span>`}
                    </div>` : ''}
            </div>
            <p class="pf-preview-recipient">${form.recipientEmail
                ? get('forms.builder.sentTo', { recipient: form.recipientEmail }) : get('forms.builder.sentNowhere')}</p>`;
    }
}

customElements.define('cayu-form-preview', FormPreview);
