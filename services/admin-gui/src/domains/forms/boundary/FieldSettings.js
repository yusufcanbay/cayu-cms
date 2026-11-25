import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { richTextLinkDialog } from '../../../shared/components/LinkTargetDialog.js';
import { baseLanguage, publicPath } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { AUTOCOMPLETE, FIELD_TYPE } from '../../../shared/contracts.js';
import { MAX_LENGTH_LIMIT, MIN_LENGTH, anyText, placeOf, textIn } from '../entity/FormBuilder.js';
import { changeableTypes, findField, hasAnswer, isConsent } from '../entity/FormModel.js';
import { WITH_MAX_LENGTH, autofillChosen, fieldMovedToStep, fieldRemoved, fieldTypeChanged, linkPageChosen, maxLengthChanged, optionAdded,
    optionRemoved, requiredChanged, textChanged, fieldMoved } from '../entity/FormBuilderSlice.js';
import { pageOptions, viewTag } from './BuilderParts.js';
import { fieldVisibility } from './FieldVisibility.js';
import '../../../shared/components/RichTextField.js';

/** The kinds of field the browser can fill in from what it knows (name, mail …). */
const AUTOFILL_TYPES = [FIELD_TYPE.TEXT, FIELD_TYPE.EMAIL, FIELD_TYPE.PHONE, FIELD_TYPE.DATE];

/**
 * <cayu-field-settings>: the settings of the chosen field — texts, type, required, autofill, length, answers of a
 * choice, the link of a checkbox, when it shows and where it stands. Reads the form builder in the store.
 */
class FieldSettings extends BaseElement {
    constructor() {
        super();
        // links in the note and the hints: a page of the website from the list, like everywhere else
        this._chooseLink = (current) => {
            const { pages, site, homePageId, view } = this.state;
            return richTextLinkDialog({ current, pages, language: site.defaultLanguage, viewLanguage: baseLanguage(view),
                pathOf: (page) => publicPath(page, site.defaultLanguage, homePageId) });
        };
    }

    extractState(state) {
        return { ...state.formBuilder, pages: state.pages.list, site: state.site.site, homePageId: state.site.homePageId };
    }

    _text(texts) {
        return textIn(texts, this.state.view);
    }

    _anyText(texts) {
        return anyText(texts, this.state.view);
    }

    _changeText(target, key, value) {
        store.dispatch(textChanged({ target, key, value }));
    }

    async _delete(field) {
        const label = this._anyText(field.label) || get(`forms.types.${field.type}`);
        if (await confirmDialog({ title: get('forms.builder.deleteFieldTitle'), text: get('forms.builder.deleteFieldText', { label }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            store.dispatch(fieldRemoved({ id: field.id }));
        }
    }

    _label(field) {
        const { view } = this.state;
        if (field.type === FIELD_TYPE.NOTE) {
            return html`
                <span class="pf-label__text" id="cayu-fb-label-text">${get('forms.builder.noteText')} ${viewTag(view)}</span>
                <cayu-rich-text labelledby="cayu-fb-label-text" .value="${this._text(field.label)}" .chooseLink="${this._chooseLink}"
                    @rich-change="${(event) => this._changeText({ field: field.id }, 'label', event.detail.html)}"></cayu-rich-text>`;
        }
        return html`
            <cayu-input control-id="cayu-fb-label" maxlength="200" .label="${html`${get('forms.label')} ${viewTag(view)}`}" .value="${this._text(field.label)}"
                .hint="${isConsent(field) ? get('forms.builder.consentLabelHint') : ''}" .placeholder="${isConsent(field) ? get('forms.builder.consentPreview') : null}"
                @field-change="${(event) => this._changeText({ field: field.id }, 'label', event.detail.value)}"></cayu-input>`;
    }

    _options(field) {
        return html`
            <fieldset class="pf-label pf-options">
                <legend>${get('forms.options')} ${viewTag(this.state.view)}</legend>
                ${field.options.map((option, index) => html`
                    <div class="pf-option-row">
                        <input class="pf-input pf-input--small pf-option-lang-input" maxlength="200"
                            aria-label="${get('forms.option', { number: index + 1 })}" placeholder="${this._anyText(option.label)}"
                            .value="${this._text(option.label)}" @input="${(event) => this._changeText({ field: field.id, option: index }, 'label', event.target.value)}">
                        <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger" ?disabled="${field.options.length === 1}"
                            aria-label="${get('forms.optionRemove', { number: index + 1 })}" title="${get('forms.optionRemove', { number: index + 1 })}"
                            @click="${() => store.dispatch(optionRemoved({ id: field.id, index }))}">${icon('x', 18)}</button>
                    </div>`)}
                <button type="button" class="pf-btn pf-btn--text pf-btn--small" @click="${() => store.dispatch(optionAdded({ id: field.id }))}">
                    ${icon('plus', 18)} ${get('forms.optionAdd')}
                </button>
            </fieldset>`;
    }

    /** A checkbox may link a page of the website — e.g. "Ich akzeptiere die Teilnahmebedingungen". */
    _checkboxLink(field) {
        const { pages, site, view } = this.state;
        return html`
            <fieldset class="pf-options">
                <legend>${get('forms.builder.checkboxLink')}</legend>
                <cayu-select control-id="cayu-fb-link-page" .label="${get('forms.builder.linkPage')}" .value="${field.linkPageId ?? ''}"
                    .options="${pageOptions(pages, site.defaultLanguage)}"
                    @field-change="${(event) => store.dispatch(linkPageChosen({ id: field.id, pageId: event.detail.value }))}"></cayu-select>
                ${field.linkPageId ? html`
                    <cayu-input control-id="cayu-fb-link-label" maxlength="80" .label="${html`${get('forms.builder.linkLabel')} ${viewTag(view)}`}"
                        .hint="${get('forms.builder.linkLabelHint')}" .value="${this._text(field.linkLabel)}"
                        @field-change="${(event) => this._changeText({ field: field.id }, 'linkLabel', event.detail.value)}"></cayu-input>` : ''}
            </fieldset>`;
    }

    /** Up and down in its step (for the keyboard, besides dragging), and into another step. */
    _position(field) {
        const definition = this.state.form.definition;
        const { step, index } = placeOf(definition, field);
        return html`
            <div class="pf-condition-section">
                <div class="pf-condition-section__title">${get('forms.builder.position')}</div>
                <div class="pf-field-editor__actions">
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === 0}"
                        @click="${() => store.dispatch(fieldMoved({ stepId: step.id, from: index, to: index - 1 }))}">${icon('arrow-up', 18)} ${get('forms.builder.moveUp')}</button>
                    <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === step.fields.length - 1}"
                        @click="${() => store.dispatch(fieldMoved({ stepId: step.id, from: index, to: index + 1 }))}">${icon('arrow-down', 18)} ${get('forms.builder.moveDown')}</button>
                </div>
                ${definition.steps.length > 1 ? html`
                    <cayu-select control-id="cayu-fb-instep" .label="${get('forms.builder.inStep')}" .value="${step.id}"
                        .options="${definition.steps.map((choice, position) => ({ value: choice.id,
                            label: `${position + 1}. ${this._anyText(choice.title) || get('forms.builder.untitledStep')}` }))}"
                        @field-change="${(event) => store.dispatch(fieldMovedToStep({ id: field.id, stepId: event.detail.value }))}"></cayu-select>` : ''}
            </div>`;
    }

    view() {
        const { form, selected, view } = this.state;
        const field = form ? findField(form.definition, selected) : null;
        if (!field) {
            return '';
        }
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header">
                    <h2 tabindex="-1">${get('forms.builder.field')}</h2>
                    <span class="pf-field-editor__type-badge">${get(`forms.types.${field.type}`)}</span>
                </div>
                <div class="pf-label">${this._label(field)}</div>
                ${field.type !== FIELD_TYPE.NOTE ? html`
                    <div class="pf-label">
                        <span class="pf-label__text" id="cayu-fb-hint-text">${get('forms.builder.fieldHint')} ${viewTag(view)}</span>
                        <cayu-rich-text labelledby="cayu-fb-hint-text" describedby="cayu-fb-hint-hint" .value="${this._text(field.hint)}" .chooseLink="${this._chooseLink}"
                            @rich-change="${(event) => this._changeText({ field: field.id }, 'hint', event.detail.html)}"></cayu-rich-text>
                        <span class="pf-hint pf-hint--small" id="cayu-fb-hint-hint">${get('forms.builder.fieldHintHint')}</span>
                    </div>` : ''}
                ${isConsent(field) ? html`<p class="pf-hint">${get('forms.builder.consentAlways')}</p>` : html`
                    <cayu-select control-id="cayu-fb-type" .label="${get('forms.type')}" .value="${field.type}"
                        .options="${changeableTypes(field).map(type => ({ value: type, label: get(`forms.types.${type}`) }))}"
                        @field-change="${(event) => store.dispatch(fieldTypeChanged({ id: field.id, type: event.detail.value }))}"></cayu-select>`}
                ${hasAnswer(field) && !isConsent(field) ? html`
                    <cayu-checkbox control-id="cayu-fb-required" .label="${get('forms.required')}" .checked="${field.required === true}"
                        @field-change="${(event) => store.dispatch(requiredChanged({ id: field.id, required: event.detail.value }))}"></cayu-checkbox>` : ''}
                ${AUTOFILL_TYPES.includes(field.type) ? html`
                    <cayu-select control-id="cayu-fb-autofill" .label="${get('forms.autocomplete')}" .hint="${get('forms.builder.autocompleteHint')}"
                        .value="${field.autocomplete ?? ''}" .options="${[{ value: '', label: '—' },
                            ...Object.values(AUTOCOMPLETE).map(value => ({ value, label: get(`forms.autocompleteOptions.${value}`) }))]}"
                        @field-change="${(event) => store.dispatch(autofillChosen({ id: field.id, autocomplete: event.detail.value }))}"></cayu-select>` : ''}
                ${WITH_MAX_LENGTH.includes(field.type) ? html`
                    <cayu-input control-id="cayu-fb-maxlength" type="number" .min="${MIN_LENGTH}" .max="${MAX_LENGTH_LIMIT}" .label="${get('forms.builder.maxLength')}"
                        .value="${String(field.maxLength ?? '')}"
                        @field-commit="${(event) => store.dispatch(maxLengthChanged({ id: field.id, maxLength: event.detail.value }))}"></cayu-input>` : ''}
                ${field.type === FIELD_TYPE.SELECT ? this._options(field) : ''}
                ${field.type === FIELD_TYPE.CHECKBOX ? this._checkboxLink(field) : ''}
                ${isConsent(field) ? '' : fieldVisibility(form.definition, field, view)}
                ${this._position(field)}
                <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._delete(field)}">
                    ${icon('trash', 18)} ${get('forms.builder.deleteField')}
                </button>
            </div>`;
    }
}

customElements.define('cayu-field-settings', FieldSettings);
