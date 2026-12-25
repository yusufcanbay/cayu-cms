import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { baseLanguage, isEasy, siteViews } from '../../../shared/utils/views.js';
import store from '../../../store/Store.js';
import { openDelivery, openTargets } from '../control/DeliveryRequests.js';
import { openFormBuilder, saveFormDraft } from '../control/FormBuilderRequests.js';
import { hasUnsavedDelivery } from '../entity/Delivery.js';
import { FORM, activeStep, anyText, saveErrorKey } from '../entity/FormBuilder.js';
import { PALETTE_TYPES, findField, hasAnswer, hasConsent } from '../entity/FormModel.js';
import { consentChosen, fieldAdded, formChanged, partChosen, stepAdded, stepChosen, stepMoved, viewChosen } from '../entity/FormBuilderSlice.js';
import { ColumnResizer } from './ColumnResizer.js';
import './FormPreview.js';
import './FormSettings.js';
import './FieldSettings.js';
import { UnsavedGuard } from '../../../shared/components/UnsavedGuard.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { FIELD_TYPE } from '../../../shared/contracts.js';

const TYPE_ICONS = { [FIELD_TYPE.NOTE]: 'file-text', [FIELD_TYPE.TEXT]: 'cursor-text', [FIELD_TYPE.TEXTAREA]: 'align-left',
    [FIELD_TYPE.EMAIL]: 'mail', [FIELD_TYPE.PHONE]: 'device-mobile', [FIELD_TYPE.DATE]: 'calendar', [FIELD_TYPE.NUMBER]: 'number',
    [FIELD_TYPE.CHECKBOX]: 'checkbox', [FIELD_TYPE.SELECT]: 'list', [FIELD_TYPE.CONSENT]: 'lock' };

/** A page id in the address: 36 characters of hex digits and dashes (a UUID). ✓ 0b7c…-…  ✗ ../admin */
const PAGE_ID = /^[0-9a-f-]{36}$/;

/** Whether the form, its endpoint or a target would lose changes if the page were left now: not saved, or not yet known to be. */
const hasUnsavedForm = ({ formBuilder, formDelivery, formTargets }) => {
    if (formBuilder.dirty || formBuilder.saving) {
        return true;
    }
    return hasUnsavedDelivery(formDelivery, formTargets);
};

/**
 * Form builder, taken over from Praxisflow: field palette left, the form as it will look in the middle (steps as
 * tabs above, cayu-form-preview), the settings of what is chosen right (cayu-form-settings, cayu-field-settings); side
 * columns can be dragged wider (ColumnResizer). Fields and steps move by dragging — or, for the keyboard, with the
 * move buttons in the settings. Texts are edited per language (tabs in the header). Saved as a whole with "Speichern";
 * the server checks everything again. The form is in the store (formBuilder); only the view stays here: the name being
 * renamed, the step dragged, the column widths.
 */
class FormBuilderPage extends BaseElement {
    constructor() {
        super();
        this._columns = new ColumnResizer(this, () => this.triggerViewUpdate());
        this._guard = new UnsavedGuard(() => hasUnsavedForm(store.getState()));
    }

    extractState(state) {
        return { ...state.formBuilder, site: state.site.site };
    }

    onBeforeEnter(location) {
        this.formId = location.params.id;
        // opened from a page in the editor ("Edit form"): the way back leads there
        const from = new URLSearchParams(location.search ?? window.location.search).get('page');
        this.backToPage = from && PAGE_ID.test(from) ? from : null;
    }

    connectedCallback() {
        super.connectedCallback();
        this._guard.start();
        // CaYu was updated: what is not saved yet is saved before the admin reloads
        this._onBeforeReload = (event) => {
            const { dirty, saving } = store.getState().formBuilder;
            if (dirty || saving) {
                event.detail.wait(store.dispatch(saveFormDraft()));
            }
        };
        window.addEventListener('cayu-before-reload', this._onBeforeReload);
        store.dispatch(openFormBuilder(this.formId));
        // here, not in their elements: those come and go with what is chosen, and loading again would drop what is typed
        store.dispatch(openDelivery(this.formId));
        store.dispatch(openTargets(this.formId));
    }

    disconnectedCallback() {
        this._guard.stop();
        window.removeEventListener('cayu-before-reload', this._onBeforeReload);
        super.disconnectedCallback();
    }

    onBeforeLeave(_location, commands) {
        return this._guard.beforeLeave(commands);
    }

    afterViewUpdate() {
        this._columns.apply();
    }

    _anyText(texts) {
        return anyText(texts, this.state.view);
    }

    _views() {
        // easy-language texts fall back to their language — only real languages are edited
        return siteViews(this.state.site).filter(view => !isEasy(view));
    }

    /** The consent has a group of its own: added once, then the button leads to it. */
    _consentGroup(definition) {
        const present = hasConsent(definition);
        return html`
            <div class="pf-palette__title pf-palette__title--group" id="cayu-fb-privacy-group">${get('forms.builder.privacyGroup')}</div>
            <div role="group" aria-labelledby="cayu-fb-privacy-group">
                <button type="button" class="pf-palette__btn" @click="${() => this._chooseConsent()}">
                    <span class="pf-palette__icon">${icon(TYPE_ICONS[FIELD_TYPE.CONSENT], 20)}</span>
                    <span class="pf-palette__label">${get(`forms.types.${FIELD_TYPE.CONSENT}`)}
                        ${present ? html`<span class="pf-palette__state">${icon('check', 16)} ${get('forms.builder.consentPresent')}</span>` : ''}</span>
                </button>
            </div>`;
    }

    _chooseConsent() {
        store.dispatch(consentChosen());
        requestAnimationFrame(() => this.querySelector('.pf-wysiwyg__editor h2')?.focus());
    }

    _addField(type) {
        store.dispatch(fieldAdded({ type, label: get(`forms.types.${type}`) }));
        // the settings of the new field are drawn with the store, before the next frame
        requestAnimationFrame(() => this.querySelector('.pf-wysiwyg__editor h2')?.focus());
    }

    // ── Dragging the steps (the fields: in cayu-form-preview) ─────────────────

    _dragStart(index, event) {
        this._draggedStep = index;
        event.dataTransfer.effectAllowed = 'move';
        event.dataTransfer.setData('text/plain', `step:${index}`);
    }

    _dragOver(event) {
        if (this._draggedStep !== undefined) {
            event.preventDefault();
            event.dataTransfer.dropEffect = 'move';
        }
    }

    _drop(index, event) {
        if (this._draggedStep === undefined) {
            return;
        }
        event.preventDefault();
        const from = this._draggedStep;
        this._draggedStep = undefined;
        store.dispatch(stepMoved({ from, to: index }));
    }

    // ── Name ──────────────────────────────────────────────────────────────────

    _rename(editing) {
        this._editingName = editing;
        this.triggerViewUpdate();
        if (editing) {
            requestAnimationFrame(() => this.querySelector('.pf-builder__name-input')?.focus());
        }
    }

    /** Done with the keyboard: back to the button the renaming began with. (A click elsewhere keeps the focus there.) */
    _backToName() {
        this.querySelector('.pf-builder__name').focus();
    }

    _commitName(value) {
        // Escape took the field away, browsers then still report that it lost the focus: the name stays
        if (!this._editingName) {
            return;
        }
        const name = value.trim();
        if (name && name !== this.state.form.name) {
            store.dispatch(formChanged({ key: 'name', value: name }));
        }
        this._rename(false);
    }

    _nameKey(event) {
        if (event.key === 'Enter') {
            // else the same key press would go on to the button focused now and start again
            event.preventDefault();
            this._commitName(event.target.value);
            this._backToName();
        }
        if (event.key === 'Escape') {
            this._rename(false);
            this._backToName();
        }
    }

    _title(form) {
        if (this._editingName) {
            return html`<input class="pf-builder__name-input" aria-label="${get('forms.name')}" maxlength="100" .value="${form.name}"
                @blur="${(event) => this._commitName(event.target.value)}" @keydown="${(event) => this._nameKey(event)}">`;
        }
        return html`<h1 class="pf-builder__heading">
            <button type="button" class="pf-builder__name" title="${get('forms.builder.rename')}" @click="${() => this._rename(true)}">
                ${form.name} ${icon('pencil', 18)}
            </button></h1>`;
    }

    _error() {
        const { error } = this.state;
        let text;
        if (error?.fallbackKey === 'forms.invalid') {
            text = get(saveErrorKey(error, get));
        } else {
            text = infoText(error);
        }
        return text ? html`<div class="pf-banner pf-banner--error pf-builder__error" role="alert">${text}</div>` : '';
    }

    /** The label of a field; a note has formatted text instead, so its kind. */
    _fieldName(field) {
        const label = hasAnswer(field) ? this._anyText(field.label) : '';
        return label || get(`forms.types.${field.type}`);
    }

    /** Conditions that went with the last change: said, else a field would be shown to everybody unnoticed. */
    _conditionsGone() {
        const { alwaysShown, form } = this.state;
        if (!alwaysShown.length) {
            return '';
        }
        const names = alwaysShown.map(id => this._fieldName(findField(form.definition, id)));
        return html`<div class="pf-banner pf-banner--info pf-builder__error">${get('forms.builder.conditionsGone', { fields: names.join(', ') })}</div>`;
    }

    _status() {
        const { dirty, message } = this.state;
        if (dirty) {
            return get('forms.builder.unsaved');
        }
        return message ? get(message) : '';
    }

    _header() {
        const { form, view, saving, dirty, selected } = this.state;
        const back = this.backToPage ? 'forms.backToPage' : 'forms.back';
        return html`
            <div class="pf-builder__header">
                <div class="pf-builder__title">
                    <a class="pf-icon-btn" href="${this.backToPage ? `/admin/pages/${this.backToPage}` : '/admin/forms'}"
                        aria-label="${get(back)}" title="${get(back)}">${icon('arrow-left', 24)}</a>
                    ${this._title(form)}
                </div>
                <div class="pf-lang-tabs" role="group" aria-label="${get('forms.builder.textLanguage')}">
                    ${this._views().map(languageView => html`
                        <button type="button" class="pf-lang-tab ${languageView === view ? 'pf-lang-tab--active' : ''}" aria-pressed="${languageView === view}"
                            @click="${() => store.dispatch(viewChosen(languageView))}"><span class="pf-lang-tab__code">${baseLanguage(languageView).toUpperCase()}</span></button>`)}
                </div>
                <div class="pf-builder__header-actions">
                    <button type="button" class="pf-btn pf-btn--text" aria-pressed="${selected === FORM}"
                        @click="${() => store.dispatch(partChosen(FORM))}">${icon('settings', 18)} ${get('forms.builder.formSettings')}</button>
                    <span class="pf-builder__status" role="status">${this._status()}</span>
                    <button type="button" class="pf-btn pf-btn--filled" ?disabled="${saving || !dirty}" @click="${() => store.dispatch(saveFormDraft())}">
                        ${saving ? get('forms.builder.saving') : get('common.save')}
                    </button>
                </div>
            </div>`;
    }

    _steps() {
        const definition = this.state.form.definition;
        const shown = activeStep(definition, this.state.activeStepId);
        return html`
            <div class="pf-tabs pf-builder__steps" role="group" aria-label="${get('forms.builder.steps')}">
                ${definition.steps.map((step, index) => html`
                    <button type="button" class="pf-tab ${step === shown ? 'pf-tab--active' : ''}" aria-pressed="${step === shown}"
                        draggable="true" @dragstart="${(event) => this._dragStart(index, event)}"
                        @dragover="${(event) => this._dragOver(event)}" @drop="${(event) => this._drop(index, event)}"
                        @click="${() => store.dispatch(stepChosen(step.id))}">
                        <span class="pf-tab__drag" aria-hidden="true">${icon('grip-vertical', 16)}</span>
                        ${index + 1}. ${this._anyText(step.title) || get('forms.builder.untitledStep')}
                    </button>`)}
                <button type="button" class="pf-tab pf-tab--add" @click="${() => store.dispatch(stepAdded({ title: get('forms.builder.newStep') }))}">
                    ${icon('plus', 18)} ${get('forms.builder.addStep')}</button>
            </div>`;
    }

    view() {
        const { loading, form, error, selected } = this.state;
        if (loading) {
            return spinner();
        }
        if (!form) {
            return html`<div class="pf-page">${errorBanner(infoText(error))}</div>`;
        }
        const fieldChosen = findField(form.definition, selected) !== null;
        return html`
            <div class="pf-builder">
                ${this._header()}
                ${this._error()}
                <div role="status">${this._conditionsGone()}</div>
                ${this._steps()}
                <div class="pf-wysiwyg">
                    <div class="pf-wysiwyg__palette" role="group" aria-labelledby="cayu-fb-palette">
                        <div class="pf-palette__title" id="cayu-fb-palette">${get('forms.builder.addField')}</div>
                        ${PALETTE_TYPES.map(type => html`
                            <button type="button" class="pf-palette__btn" @click="${() => this._addField(type)}">
                                <span class="pf-palette__icon">${icon(TYPE_ICONS[type], 20)}</span>
                                <span>${get(`forms.types.${type}`)}</span>
                            </button>`)}
                        ${this._consentGroup(form.definition)}
                    </div>
                    ${this._columns.handle('palette')}
                    <div class="pf-wysiwyg__preview"><cayu-form-preview></cayu-form-preview></div>
                    ${this._columns.handle('editor')}
                    <aside class="pf-wysiwyg__editor" aria-label="${get('forms.builder.settings')}">
                        ${fieldChosen ? html`<cayu-field-settings></cayu-field-settings>` : html`<cayu-form-settings></cayu-form-settings>`}
                    </aside>
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-form-builder-page', FormBuilderPage);
