import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { baseLanguage, isEasy, pageTitle, publicPath, siteViews } from '../../../shared/utils/views.js';
import { loadHomePage, loadPages, loadSite } from '../../pages/control/PageControl.js';
import { richTextLinkDialog } from '../../../shared/components/LinkTargetDialog.js';
import { deleteForm, loadForm, saveForm } from '../control/FormControl.js';
import { FIELD_TYPES, changeType, conditionTargets, conditionTypesFor, findField, hasAnswer, move, newCondition, newField,
    nextId, normalize, removeField } from '../control/FormModel.js';
import { LIMITS, clampWidth, loadWidths, saveWidths } from '../control/ColumnWidths.js';
import '../../../shared/components/RichTextField.js';
import './FormDelivery.js';
import './FormTargets.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { PAGE_TYPE } from '../../../shared/contracts.js';
import { AUTOCOMPLETE, CONDITION, FIELD_TYPE } from '../../../shared/contracts.js';

const TYPE_ICONS = { [FIELD_TYPE.NOTE]: 'file-text', [FIELD_TYPE.TEXT]: 'cursor-text', [FIELD_TYPE.TEXTAREA]: 'align-left',
    [FIELD_TYPE.EMAIL]: 'mail', [FIELD_TYPE.PHONE]: 'device-mobile', [FIELD_TYPE.DATE]: 'calendar', [FIELD_TYPE.NUMBER]: 'number',
    [FIELD_TYPE.CHECKBOX]: 'checkbox', [FIELD_TYPE.SELECT]: 'list' };
const AUTOFILL_TYPES = [FIELD_TYPE.TEXT, FIELD_TYPE.EMAIL, FIELD_TYPE.PHONE, FIELD_TYPE.DATE];
const FORM = '__form__';
const STEP = '__step__';

/**
 * Form builder, taken over from Praxisflow: field palette left, the form as it will look in the middle (steps as
 * tabs above), the settings of what is chosen right; side columns can be dragged wider. Fields and steps move by
 * dragging — or, for the keyboard, with the move buttons in the settings. Texts are edited per language (tabs in the
 * header). Saved as a whole with "Speichern"; the server checks everything again.
 */
class FormBuilderPage extends BaseElement {
    constructor() {
        super();
        this.state = {
            loading: true, form: null, site: null, pages: [], allPages: [], homePageId: null, view: null, activeStepId: null, selected: FORM,
            dirty: false, saving: false, message: null, error: null, editingName: false, columns: loadWidths(),
        };
        this._drag = null;
        // links in the note and the hints: a page of the website from the list, like everywhere else
        this._chooseLink = (current) => {
            const { allPages, site, homePageId, view } = this.state;
            return richTextLinkDialog({ current, pages: allPages, language: site.defaultLanguage, viewLanguage: baseLanguage(view),
                pathOf: (page) => publicPath(page, site.defaultLanguage, homePageId) });
        };
    }

    onBeforeEnter(location) {
        this.formId = location.params.id;
        // opened from a page in the editor ("Edit form"): the way back leads there
        const from = new URLSearchParams(location.search ?? window.location.search).get('page');
        this.backToPage = from && /^[0-9a-f-]{36}$/.test(from) ? from : null;
    }

    connectedCallback() {
        super.connectedCallback();
        this._onBeforeUnload = (event) => {
            if (this.state.dirty) {
                event.preventDefault();
            }
        };
        window.addEventListener('beforeunload', this._onBeforeUnload);
        // CaYu was updated: what is not saved yet is saved before the admin reloads
        this._onBeforeReload = (event) => {
            if (this.state.dirty) {
                event.detail.wait(this._save());
            }
        };
        window.addEventListener('cayu-before-reload', this._onBeforeReload);
        Promise.all([loadForm(this.formId), loadSite(), loadPages(), loadHomePage()])
            .then(([form, site, pages, home]) => {
                form.definition = normalize(form.definition);
                const views = siteViews(site).filter(view => !isEasy(view));
                // all pages for links in texts; only pages (no posts) for the privacy page and checkbox links
                this._set({ loading: false, form, site, allPages: pages, homePageId: home.pageId,
                    pages: pages.filter(page => page.type === PAGE_TYPE.PAGE), view: views[0],
                    activeStepId: form.definition.steps[0].id });
            })
            .catch(() => this._set({ loading: false, error: get('errors.load') }));
    }

    disconnectedCallback() {
        window.removeEventListener('beforeunload', this._onBeforeUnload);
        window.removeEventListener('cayu-before-reload', this._onBeforeReload);
        super.disconnectedCallback();
    }

    /** Every edit goes through here: marks the form as changed. */
    _change(mutate) {
        mutate(this.state.form.definition, this.state.form);
        this._set({ dirty: true, message: null });
    }

    get _definition() {
        return this.state.form.definition;
    }

    _views() {
        // easy-language texts fall back to their language — only real languages are edited
        return siteViews(this.state.site).filter(view => !isEasy(view));
    }

    _activeStep() {
        return this._definition.steps.find(step => step.id === this.state.activeStepId) ?? this._definition.steps[0];
    }

    _selectedField() {
        return findField(this._definition, this.state.selected);
    }

    /** Text in the language being edited; else, greyed in the preview, the first there is. */
    _text(texts) {
        return texts?.[this.state.view] ?? '';
    }

    _anyText(texts) {
        return this._text(texts) || Object.values(texts ?? {})[0] || '';
    }

    _setText(holder, key, value) {
        this._change(() => {
            holder[key] = holder[key] ?? {};
            if (value.trim()) {
                holder[key][this.state.view] = value;
            } else {
                delete holder[key][this.state.view];
            }
        });
    }

    // ── Saving ────────────────────────────────────────────────────────────────

    async _save() {
        const { form } = this.state;
        this._set({ saving: true, error: null, message: null });
        try {
            const saved = await saveForm(form.id, { name: form.name, recipientEmail: form.recipientEmail, definition: form.definition });
            saved.definition = normalize(saved.definition);
            this._set({ form: saved, saving: false, dirty: false, message: get('forms.saved') });
        } catch (err) {
            const detail = err?.response?.data?.details?.field;
            const text = errorCode(err) === 'form.invalid' && detail ? get(`forms.invalidDetail.${detail}`) : '';
            this._set({ saving: false, error: text && !text.startsWith('[') ? text : get('forms.invalid') });
        }
    }

    async _deleteForm() {
        if (!await confirmDialog({ title: get('forms.deleteTitle'), text: get('forms.deleteText', { name: this.state.form.name }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            return;
        }
        try {
            await deleteForm(this.state.form.id);
            this.state.dirty = false;
            location.assign('/admin/forms');
        } catch (err) {
            this._set({ error: errorCode(err) === 'form.inUse' ? get('errors.form.inUse') : get('errors.generic') });
        }
    }

    // ── Steps and fields ──────────────────────────────────────────────────────

    _addStep() {
        const id = nextId(this._definition.steps.map(step => step.id), 'schritt');
        this._change(definition => definition.steps.push({ id, title: { [this.state.view]: get('forms.builder.newStep') }, fields: [] }));
        this._set({ activeStepId: id, selected: STEP });
    }

    async _deleteStep() {
        const step = this._activeStep();
        if (!await confirmDialog({ title: get('forms.builder.deleteStepTitle'),
            text: get('forms.builder.deleteStepText', { title: this._anyText(step.title) || get('forms.builder.untitledStep') }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            return;
        }
        this._change(definition => {
            step.fields.map(field => field.id).forEach(id => removeField(definition, id));
            definition.steps = definition.steps.filter(other => other !== step);
        });
        this._set({ activeStepId: this._definition.steps[0].id, selected: FORM });
    }

    /** Another step: a chosen field of the old step is no longer in view, so its settings make way for the step's. */
    _selectStep(step) {
        const field = this._selectedField();
        this._set({ activeStepId: step.id, selected: field && !step.fields.includes(field) ? STEP : this.state.selected });
    }

        _addField(type) {
        const field = newField(this._definition, type, this.state.view, get(`forms.types.${type}`));
        this._change(() => this._activeStep().fields.push(field));
        this._set({ selected: field.id });
        this.querySelector('.pf-wysiwyg__editor h2')?.focus();
    }

    async _deleteField(field) {
        if (!await confirmDialog({ title: get('forms.builder.deleteFieldTitle'),
            text: get('forms.builder.deleteFieldText', { label: this._anyText(field.label) || get(`forms.types.${field.type}`) }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            return;
        }
        this._change(definition => removeField(definition, field.id));
        this._set({ selected: FORM });
    }

    _moveFieldTo(field, stepId) {
        this._change(definition => {
            const from = definition.steps.find(step => step.fields.includes(field));
            from.fields = from.fields.filter(other => other !== field);
            definition.steps.find(step => step.id === stepId).fields.push(field);
        });
        this._set({ activeStepId: stepId });
    }

    // ── Drag and drop (fields within a step, steps among each other) ──────────

    _dragStart(kind, index, event) {
        this._drag = { kind, index };
        event.dataTransfer.effectAllowed = 'move';
        event.dataTransfer.setData('text/plain', `${kind}:${index}`);
    }

    _dragOver(kind, event) {
        if (this._drag?.kind === kind) {
            event.preventDefault();
            event.dataTransfer.dropEffect = 'move';
        }
    }

    _drop(kind, index, event) {
        if (this._drag?.kind !== kind) {
            return;
        }
        event.preventDefault();
        const from = this._drag.index;
        this._drag = null;
        this._change(definition => move(kind === 'step' ? definition.steps : this._activeStep().fields, from, index));
    }

    // ── Resizable side columns (as in Praxisflow) ─────────────────────────────

    afterViewUpdate() {
        this._applyColumnWidths();
    }

    // dragged widths are free pixel values, so no class can hold them: CSS variables on the grid, its layout stays in .pf-wysiwyg
    _applyColumnWidths() {
        const grid = this.querySelector('.pf-wysiwyg');
        if (!grid) {
            return;
        }
        const { palette, editor } = this.state.columns;
        this._applyWidth(grid, '--pf-palette-width', palette);
        this._applyWidth(grid, '--pf-editor-width', editor);
    }

    _applyWidth(grid, name, width) {
        if (width === null) {
            grid.style.removeProperty(name);
        } else {
            grid.style.setProperty(name, `${width}px`);
        }
    }

    _columnElement(column) {
        return this.querySelector(column === 'palette' ? '.pf-wysiwyg__palette' : '.pf-wysiwyg__editor');
    }

    _availableFor(column) {
        const grid = this.querySelector('.pf-wysiwyg');
        const other = this._columnElement(column === 'palette' ? 'editor' : 'palette');
        if (!grid || !other) {
            return NaN;
        }
        const handles = [...grid.querySelectorAll('.pf-resizer')].reduce((sum, handle) => sum + handle.getBoundingClientRect().width, 0);
        return grid.getBoundingClientRect().width - other.getBoundingClientRect().width - handles;
    }

    _setColumnWidth(column, width) {
        this._set({ columns: { ...this.state.columns, [column]: clampWidth(column, width, this._availableFor(column)) } });
    }

    _startResize(column, event) {
        event.preventDefault();
        const handle = event.currentTarget;
        const startX = event.clientX;
        const startWidth = this._columnElement(column).getBoundingClientRect().width;
        // the palette grows to the right, the editor to the left
        const direction = column === 'palette' ? 1 : -1;
        handle.setPointerCapture?.(event.pointerId);
        handle.classList.add('pf-resizer--active');
        const moveTo = (event) => this._setColumnWidth(column, startWidth + direction * (event.clientX - startX));
        const end = () => {
            handle.removeEventListener('pointermove', moveTo);
            handle.removeEventListener('pointerup', end);
            handle.removeEventListener('pointercancel', end);
            handle.classList.remove('pf-resizer--active');
            saveWidths(this.state.columns);
        };
        handle.addEventListener('pointermove', moveTo);
        handle.addEventListener('pointerup', end);
        handle.addEventListener('pointercancel', end);
    }

    // keyboard: arrow keys move the handle, Home goes back to the default width
    _resizeByKey(column, event) {
        const step = event.shiftKey ? 64 : 16;
        const direction = column === 'palette' ? 1 : -1;
        if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
            event.preventDefault();
            const width = this._columnElement(column).getBoundingClientRect().width;
            this._setColumnWidth(column, width + (event.key === 'ArrowRight' ? step : -step) * direction);
            saveWidths(this.state.columns);
        } else if (event.key === 'Home') {
            event.preventDefault();
            this._resetColumn(column);
        }
    }

    _resetColumn(column) {
        const columns = { ...this.state.columns, [column]: null };
        saveWidths(columns);
        this._set({ columns });
    }

    _columnWidth(column) {
        const width = this.state.columns[column] ?? this._columnElement(column)?.getBoundingClientRect().width;
        return Math.round(width || LIMITS[column].min);
    }

    _resizer(column) {
        const label = get(column === 'palette' ? 'forms.builder.resizePalette' : 'forms.builder.resizeEditor');
        return html`
            <div class="pf-resizer" role="separator" aria-orientation="vertical" tabindex="0"
                aria-valuenow="${this._columnWidth(column)}" aria-valuemin="${LIMITS[column].min}" aria-valuemax="${LIMITS[column].max}"
                aria-label="${label}" title="${label}"
                @pointerdown="${(event) => this._startResize(column, event)}"
                @dblclick="${() => this._resetColumn(column)}"
                @keydown="${(event) => this._resizeByKey(column, event)}"></div>`;
    }

    // ── Preview (middle) ──────────────────────────────────────────────────────

    /** "Nur wenn Anliegen ist Termin" */
    _conditionLabel(field) {
        const condition = field.condition;
        const trigger = findField(this._definition, condition.field);
        const name = this._anyText(trigger?.label) || condition.field;
        const optionText = (value) => this._anyText(trigger?.options?.find(option => option.value === value)?.label) || value;
        const values = condition.type === CONDITION.IN ? (condition.values ?? []).map(optionText).join(', ') : optionText(condition.value);
        return get(`forms.builder.conditionShort.${condition.type}`, { field: name, values });
    }

    _previewInput(field) {
        switch (field.type) {
            case FIELD_TYPE.NOTE:
                // as plain text: the preview field is a button, lists and links do not belong inside
                return html`<span class="pf-preview-label">${this._plain(this._anyText(field.label))}</span>`;
            case FIELD_TYPE.TEXTAREA:
                return html`<span class="pf-form-input pf-form-textarea"></span>`;
            case FIELD_TYPE.CHECKBOX:
                return html`<span class="pf-form-check"><span class="pf-form-check__box"></span>${this._anyText(field.label)}${field.required
                    ? html`<span class="pf-form-required"> *</span>` : ''}</span>`;
            case FIELD_TYPE.SELECT:
                return (field.options?.length ?? 0) <= 4
                    ? html`<span class="pf-form-toggle-group">${(field.options ?? []).map(option => html`
                        <span class="pf-form-toggle">${this._anyText(option.label) || '…'}</span>`)}</span>`
                    : html`<span class="pf-form-input">${get('forms.builder.selectPlaceholder')}</span>`;
            default:
                return html`<span class="pf-form-input">${field.type === FIELD_TYPE.DATE ? 'TT.MM.JJJJ' : ''}</span>`;
        }
    }

    /** Formatted text as plain text with its line breaks and bullets (shown with white-space: pre-line). */
    _plain(htmlText) {
        const holder = document.createElement('div');
        holder.innerHTML = htmlText.replace(/<li[^>]*>/g, '• ').replace(/<\/(p|li)>|<br\s*\/?>/g, '\n');
        return holder.textContent.trim();
    }

    /** The help text below the label, as plain text like a note. */
    _previewHint(field) {
        const hint = field.type === FIELD_TYPE.NOTE ? '' : this._plain(this._anyText(field.hint));
        return hint ? html`<span class="pf-preview-label pf-preview-hint">${hint}</span>` : '';
    }

    _previewField(field, index) {
        const { selected } = this.state;
        const label = this._anyText(field.label);
        return html`
            <li class="pf-preview-field ${field.id === selected ? 'pf-preview-field--selected' : ''}"
                @dragover="${(event) => this._dragOver('field', event)}" @drop="${(event) => this._drop('field', index, event)}">
                <span class="pf-preview-field__drag" draggable="true" title="${get('forms.builder.dragToSort')}" aria-hidden="true"
                    @dragstart="${(event) => this._dragStart('field', index, event)}">${icon('grip-vertical', 20)}</span>
                <button type="button" class="pf-preview-field__body" aria-pressed="${field.id === selected}"
                    @click="${() => this._set({ selected: field.id })}">
                    ${field.condition ? html`<span class="pf-preview-condition">${this._conditionLabel(field)}</span>` : ''}
                    ${field.type !== FIELD_TYPE.CHECKBOX && field.type !== FIELD_TYPE.NOTE ? html`
                        <span class="pf-form-label ${this._text(field.label) ? '' : 'pf-form-label--other-language'}">
                            ${label || get(`forms.types.${field.type}`)}${field.required ? html`<span class="pf-form-required"> *</span>` : ''}
                        </span>` : ''}
                    ${field.type !== FIELD_TYPE.CHECKBOX ? this._previewHint(field) : ''}
                    ${this._previewInput(field)}
                    ${field.type === FIELD_TYPE.CHECKBOX ? this._previewHint(field) : ''}
                </button>
            </li>`;
    }

    _preview() {
        const definition = this._definition;
        const step = this._activeStep();
        const stepIndex = definition.steps.indexOf(step) + 1;
        const { selected, form } = this.state;
        return html`
            <div class="pf-tablet-frame">
                ${definition.steps.length > 1 ? html`
                    <div class="pf-form-progress">
                        ${get('forms.builder.stepProgress', { index: stepIndex, total: definition.steps.length })}
                        <progress class="pf-progress" value="${stepIndex}" max="${definition.steps.length}"></progress>
                    </div>` : ''}
                <button type="button" class="pf-form-step-title ${selected === STEP ? 'pf-form-step-title--selected' : ''}"
                    aria-pressed="${selected === STEP}" @click="${() => this._set({ selected: STEP })}">
                    ${this._anyText(step.title) || get('forms.builder.stepTitlePlaceholder')}
                    <span class="pf-form-step-title__hint">${icon('pencil', 18)}</span>
                </button>
                <ol class="pf-wysiwyg__field-list" role="list" aria-label="${get('forms.builder.fieldsOfStep')}">
                    ${step.fields.map((field, index) => this._previewField(field, index))}
                </ol>
                ${!step.fields.length ? html`<div class="pf-preview-empty">${get('forms.builder.noFields')}</div>` : ''}
                ${stepIndex === definition.steps.length ? html`
                    <div class="pf-preview-end">
                        <span class="pf-form-check"><span class="pf-form-check__box"></span>${get('forms.builder.consentPreview')}</span>
                        <span class="pf-preview-submit">${this._anyText(definition.submitLabel) || get('forms.builder.submitDefault')}</span>
                        <span class="pf-hint pf-hint--small">${get('forms.consentAlways')}</span>
                    </div>` : ''}
            </div>
            <p class="pf-preview-recipient">${get('forms.builder.sentTo', { recipient: form.recipientEmail })}</p>`;
    }

    // ── Settings (right) ──────────────────────────────────────────────────────

    _viewTag() {
        return html`<span class="cayu-view-tag">${baseLanguage(this.state.view).toUpperCase()}</span>`;
    }

    _formSettings() {
        const { form, pages, site } = this.state;
        const definition = this._definition;
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header"><h2 tabindex="-1">${get('forms.builder.formSettings')}</h2></div>
                <div class="pf-label">
                    <label for="cayu-fb-name">${get('forms.name')}</label>
                    <input id="cayu-fb-name" class="pf-input" required maxlength="100" aria-describedby="cayu-fb-name-hint" .value="${form.name}"
                        @input="${(event) => this._change((editedDefinition, editedForm) => { editedForm.name = event.target.value; })}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-name-hint">${get('forms.nameHint')}</span>
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-recipient">${get('forms.recipient')}</label>
                    <input id="cayu-fb-recipient" class="pf-input" type="email" required maxlength="254" aria-describedby="cayu-fb-recipient-hint"
                        .value="${form.recipientEmail}" @input="${(event) => this._change((editedDefinition, editedForm) => { editedForm.recipientEmail = event.target.value; })}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-recipient-hint">${get('forms.recipientHint')}</span>
                </div>
                <cayu-form-delivery .formId="${form.id}"></cayu-form-delivery>
                <cayu-form-targets .formId="${form.id}"></cayu-form-targets>
                <div class="pf-label">
                    <label for="cayu-fb-privacy">${get('forms.privacyPage')}</label>
                    <select id="cayu-fb-privacy" class="pf-input pf-input--select" aria-describedby="cayu-fb-privacy-hint"
                        @change="${(event) => this._change(editedDefinition => { if (event.target.value) { editedDefinition.consentPageId = event.target.value; } else { delete editedDefinition.consentPageId; } })}">
                        <option value="" ?selected="${!definition.consentPageId}">—</option>
                        ${pages.map(page => html`<option value="${page.id}" ?selected="${page.id === definition.consentPageId}">${pageTitle(page, site.defaultLanguage)}</option>`)}
                    </select>
                    <span class="pf-hint pf-hint--small" id="cayu-fb-privacy-hint">${get('forms.privacyPageHint')}</span>
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-submit">${get('forms.submitLabel')} ${this._viewTag()}</label>
                    <input id="cayu-fb-submit" class="pf-input" maxlength="60" .value="${this._text(definition.submitLabel)}"
                        @input="${(event) => this._setText(definition, 'submitLabel', event.target.value)}">
                </div>
                <div class="pf-label">
                    <label for="cayu-fb-success">${get('forms.successMessage')} ${this._viewTag()}</label>
                    <textarea id="cayu-fb-success" class="pf-input pf-input--textarea" rows="3" maxlength="500" aria-describedby="cayu-fb-texts-hint"
                        .value="${this._text(definition.successMessage)}"
                        @input="${(event) => this._setText(definition, 'successMessage', event.target.value)}"></textarea>
                    <span class="pf-hint pf-hint--small" id="cayu-fb-texts-hint">${get('forms.textsHint')}</span>
                </div>
                <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._deleteForm()}">
                    ${icon('trash', 18)} ${get('forms.builder.deleteForm')}
                </button>
            </div>`;
    }

    _stepSettings() {
        const definition = this._definition;
        const step = this._activeStep();
        const index = definition.steps.indexOf(step);
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header"><h2 tabindex="-1">${get('forms.builder.step')}</h2></div>
                <div class="pf-label">
                    <label for="cayu-fb-step-title">${get('forms.builder.stepTitle')} ${this._viewTag()}</label>
                    <input id="cayu-fb-step-title" class="pf-input" maxlength="120" aria-describedby="cayu-fb-step-hint" .value="${this._text(step.title)}"
                        @input="${(event) => this._setText(step, 'title', event.target.value)}">
                    <span class="pf-hint pf-hint--small" id="cayu-fb-step-hint">${get('forms.builder.stepTitleHint')}</span>
                </div>
                ${definition.steps.length > 1 ? html`
                    <div class="pf-field-editor__actions">
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === 0}"
                            @click="${() => this._change(editedDefinition => move(editedDefinition.steps, index, index - 1))}">${icon('arrow-left', 18)} ${get('forms.builder.stepEarlier')}</button>
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === definition.steps.length - 1}"
                            @click="${() => this._change(editedDefinition => move(editedDefinition.steps, index, index + 1))}">${get('forms.builder.stepLater')} ${icon('arrow-right', 18)}</button>
                    </div>
                    <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._deleteStep()}">
                        ${icon('trash', 18)} ${get('forms.builder.deleteStep')}
                    </button>` : html`<p class="pf-hint pf-hint--small">${get('forms.builder.oneStepHint')}</p>`}
            </div>`;
    }

    _fieldSettings(field) {
        const definition = this._definition;
        const step = definition.steps.find(candidate => candidate.fields.includes(field));
        const index = step.fields.indexOf(field);
        return html`
            <div class="pf-field-editor">
                <div class="pf-field-editor__header">
                    <h2 tabindex="-1">${get('forms.builder.field')}</h2>
                    <span class="pf-field-editor__type-badge">${get(`forms.types.${field.type}`)}</span>
                </div>
                <div class="pf-label">
                    ${field.type === FIELD_TYPE.NOTE
                        ? html`<span class="pf-label__text" id="cayu-fb-label-text">${get('forms.builder.noteText')} ${this._viewTag()}</span>`
                        : html`<label for="cayu-fb-label">${get('forms.label')} ${this._viewTag()}</label>`}
                    ${field.type === FIELD_TYPE.NOTE
                        ? html`<cayu-rich-text labelledby="cayu-fb-label-text" .value="${this._text(field.label)}" .chooseLink="${this._chooseLink}"
                            @rich-change="${(event) => this._setText(field, 'label', event.detail.html)}"></cayu-rich-text>`
                        : html`<input id="cayu-fb-label" class="pf-input" maxlength="200" .value="${this._text(field.label)}"
                            @input="${(event) => this._setText(field, 'label', event.target.value)}">`}
                </div>
                ${field.type !== FIELD_TYPE.NOTE ? html`
                    <div class="pf-label">
                        <span class="pf-label__text" id="cayu-fb-hint-text">${get('forms.builder.fieldHint')} ${this._viewTag()}</span>
                        <cayu-rich-text labelledby="cayu-fb-hint-text" describedby="cayu-fb-hint-hint" .value="${this._text(field.hint)}" .chooseLink="${this._chooseLink}"
                            @rich-change="${(event) => this._setText(field, 'hint', event.detail.html)}"></cayu-rich-text>
                        <span class="pf-hint pf-hint--small" id="cayu-fb-hint-hint">${get('forms.builder.fieldHintHint')}</span>
                    </div>` : ''}
                <div class="pf-label">
                    <label for="cayu-fb-type">${get('forms.type')}</label>
                    <select id="cayu-fb-type" class="pf-input pf-input--select" @change="${(event) => this._change(() => changeType(field, event.target.value))}">
                        ${FIELD_TYPES.map(type => html`<option value="${type}" ?selected="${type === field.type}">${get(`forms.types.${type}`)}</option>`)}
                    </select>
                </div>
                ${hasAnswer(field) ? html`
                    <label class="pf-label pf-label--checkbox">
                        <input type="checkbox" .checked="${field.required === true}"
                            @change="${(event) => this._change(() => { field.required = event.target.checked; })}">
                        ${get('forms.required')}
                    </label>` : ''}
                ${AUTOFILL_TYPES.includes(field.type) ? html`
                    <div class="pf-label">
                        <label for="cayu-fb-autofill">${get('forms.autocomplete')}</label>
                        <select id="cayu-fb-autofill" class="pf-input pf-input--select" aria-describedby="cayu-fb-autofill-hint"
                            @change="${(event) => this._change(() => { if (event.target.value) { field.autocomplete = event.target.value; } else { delete field.autocomplete; } })}">
                            <option value="" ?selected="${!field.autocomplete}">—</option>
                            ${Object.values(AUTOCOMPLETE).map(value => html`<option value="${value}" ?selected="${value === field.autocomplete}">${get(`forms.autocompleteOptions.${value}`)}</option>`)}
                        </select>
                        <span class="pf-hint pf-hint--small" id="cayu-fb-autofill-hint">${get('forms.builder.autocompleteHint')}</span>
                    </div>` : ''}
                ${field.type === FIELD_TYPE.TEXT || field.type === FIELD_TYPE.TEXTAREA ? html`
                    <div class="pf-label">
                        <label for="cayu-fb-maxlength">${get('forms.builder.maxLength')}</label>
                        <input id="cayu-fb-maxlength" class="pf-input pf-input--small" type="number" min="1" max="10000" .value="${String(field.maxLength ?? '')}"
                            @change="${(event) => this._change(() => { field.maxLength = Math.max(1, Math.min(10000, Number(event.target.value) || 1)); })}">
                    </div>` : ''}
                ${field.type === FIELD_TYPE.SELECT ? this._options(field) : ''}
                ${field.type === FIELD_TYPE.CHECKBOX ? this._checkboxLink(field) : ''}
                ${this._visibility(field)}
                <div class="pf-condition-section">
                    <div class="pf-condition-section__title">${get('forms.builder.position')}</div>
                    <div class="pf-field-editor__actions">
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === 0}"
                            @click="${() => this._change(() => move(step.fields, index, index - 1))}">${icon('arrow-up', 18)} ${get('forms.builder.moveUp')}</button>
                        <button type="button" class="pf-btn pf-btn--outlined pf-btn--small" ?disabled="${index === step.fields.length - 1}"
                            @click="${() => this._change(() => move(step.fields, index, index + 1))}">${icon('arrow-down', 18)} ${get('forms.builder.moveDown')}</button>
                    </div>
                    ${definition.steps.length > 1 ? html`
                        <div class="pf-label">
                            <label for="cayu-fb-instep">${get('forms.builder.inStep')}</label>
                            <select id="cayu-fb-instep" class="pf-input pf-input--select" @change="${(event) => this._moveFieldTo(field, event.target.value)}">
                                ${definition.steps.map((choice, position) => html`<option value="${choice.id}" ?selected="${choice === step}">${position + 1}. ${this._anyText(choice.title) || get('forms.builder.untitledStep')}</option>`)}
                            </select>
                        </div>` : ''}
                </div>
                <button type="button" class="pf-btn pf-btn--text pf-btn--danger" @click="${() => this._deleteField(field)}">
                    ${icon('trash', 18)} ${get('forms.builder.deleteField')}
                </button>
            </div>`;
    }

    _options(field) {
        return html`
            <fieldset class="pf-label pf-options">
                <legend>${get('forms.options')} ${this._viewTag()}</legend>
                ${field.options.map((option, index) => html`
                    <div class="pf-option-row">
                        <input class="pf-input pf-input--small pf-option-lang-input" maxlength="200"
                            aria-label="${get('forms.option', { number: index + 1 })}" placeholder="${this._anyText(option.label)}"
                            .value="${this._text(option.label)}" @input="${(event) => this._setText(option, 'label', event.target.value)}">
                        <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger" ?disabled="${field.options.length === 1}"
                            aria-label="${get('forms.optionRemove', { number: index + 1 })}" title="${get('forms.optionRemove', { number: index + 1 })}"
                            @click="${() => this._change(() => field.options.splice(index, 1))}">${icon('x', 18)}</button>
                    </div>`)}
                <button type="button" class="pf-btn pf-btn--text pf-btn--small"
                    @click="${() => this._change(() => field.options.push({ value: nextId(field.options.map(option => option.value), 'option'), label: {} }))}">
                    ${icon('plus', 18)} ${get('forms.optionAdd')}
                </button>
            </fieldset>`;
    }

    /** A checkbox may link a page of the website — e.g. "Ich akzeptiere die Teilnahmebedingungen". */
    _checkboxLink(field) {
        const { pages, site } = this.state;
        return html`
            <fieldset class="pf-options">
                <legend>${get('forms.builder.checkboxLink')}</legend>
                <div class="pf-label">
                    <label for="cayu-fb-link-page">${get('forms.builder.linkPage')}</label>
                    <select id="cayu-fb-link-page" class="pf-input pf-input--select"
                        @change="${(event) => this._change(() => {
                            if (event.target.value) { field.linkPageId = event.target.value; } else { delete field.linkPageId; delete field.linkLabel; }
                        })}">
                        <option value="" ?selected="${!field.linkPageId}">—</option>
                        ${pages.map(page => html`<option value="${page.id}" ?selected="${page.id === field.linkPageId}">${pageTitle(page, site.defaultLanguage)}</option>`)}
                    </select>
                </div>
                ${field.linkPageId ? html`
                    <div class="pf-label">
                        <label for="cayu-fb-link-label">${get('forms.builder.linkLabel')} ${this._viewTag()}</label>
                        <input id="cayu-fb-link-label" class="pf-input" maxlength="80" aria-describedby="cayu-fb-link-hint"
                            .value="${this._text(field.linkLabel)}" @input="${(event) => this._setText(field, 'linkLabel', event.target.value)}">
                        <span class="pf-hint pf-hint--small" id="cayu-fb-link-hint">${get('forms.builder.linkLabelHint')}</span>
                    </div>` : ''}
            </fieldset>`;
    }

    /** "Immer sichtbar" or "Nur wenn …": field, kind of condition, answer(s). */
    _visibility(field) {
        const groups = conditionTargets(this._definition, field.id);
        const condition = field.condition;
        const trigger = condition ? findField(this._definition, condition.field) : null;
        const name = `cayu-fb-visibility-${field.id}`;
        return html`
            <fieldset class="pf-condition-section">
                <legend class="pf-condition-section__title">${get('forms.builder.visibility')}</legend>
                <label class="pf-condition-radio">
                    <input type="radio" name="${name}" .checked="${!condition}" @change="${() => this._change(() => { delete field.condition; })}">
                    ${get('forms.builder.alwaysVisible')}
                </label>
                <label class="pf-condition-radio">
                    <input type="radio" name="${name}" .checked="${Boolean(condition)}" ?disabled="${!groups.length}"
                        @change="${() => this._change(() => { field.condition = newCondition(groups[0].fields[0]); })}">
                    ${get('forms.builder.onlyWhen')}
                </label>
                ${!groups.length ? html`<span class="pf-hint pf-hint--small">${get('forms.builder.noConditionFields')}</span>` : ''}
                ${condition && trigger ? html`
                    <div class="pf-condition-details">
                        <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionField')}"
                            @change="${(event) => this._change(() => { field.condition = newCondition(findField(this._definition, event.target.value)); })}">
                            ${groups.map(group => html`
                                <optgroup label="${this._anyText(group.step.title) || get('forms.builder.untitledStep')}">
                                    ${group.fields.map(choice => html`<option value="${choice.id}" ?selected="${choice.id === condition.field}">${this._anyText(choice.label) || get(`forms.types.${choice.type}`)}</option>`)}
                                </optgroup>`)}
                        </select>
                        <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionType')}"
                            @change="${(event) => this._change(() => { field.condition = newCondition(trigger, event.target.value); })}">
                            ${conditionTypesFor(trigger).map(type => html`<option value="${type}" ?selected="${type === condition.type}">${get(`forms.builder.conditionTypes.${type}`)}</option>`)}
                        </select>
                        ${condition.type === CONDITION.EQUALS ? html`
                            <select class="pf-input pf-input--select pf-input--small" aria-label="${get('forms.builder.conditionValue')}"
                                @change="${(event) => this._change(() => { condition.value = event.target.value; })}">
                                ${trigger.options.map(option => html`<option value="${option.value}" ?selected="${option.value === condition.value}">${this._anyText(option.label) || option.value}</option>`)}
                            </select>` : ''}
                        ${condition.type === CONDITION.IN ? html`
                            <div class="pf-condition-values" role="group" aria-label="${get('forms.builder.conditionValue')}">
                                ${trigger.options.map(option => html`
                                    <label class="pf-label pf-label--checkbox">
                                        <input type="checkbox" .checked="${(condition.values ?? []).includes(option.value)}"
                                            @change="${(event) => this._change(() => {
                                                condition.values = (condition.values ?? []).filter(value => value !== option.value);
                                                if (event.target.checked) { condition.values.push(option.value); }
                                            })}">
                                        ${this._anyText(option.label) || option.value}
                                    </label>`)}
                            </div>` : ''}
                    </div>` : ''}
            </fieldset>`;
    }

    _settings() {
        const { selected } = this.state;
        const field = this._selectedField();
        if (field) {
            return this._fieldSettings(field);
        }
        return selected === STEP ? this._stepSettings() : this._formSettings();
    }

    // ── Page ──────────────────────────────────────────────────────────────────

    _commitName(value) {
        const name = value.trim();
        if (name && name !== this.state.form.name) {
            this._change((definition, form) => { form.name = name; });
        }
        this._set({ editingName: false });
    }

    view() {
        const { loading, form, view, saving, dirty, message, error, editingName, selected } = this.state;
        if (loading) {
            return spinner();
        }
        if (!form) {
            return html`<div class="pf-page">${errorBanner(error)}</div>`;
        }
        const definition = this._definition;
        const activeStep = this._activeStep();
        return html`
            <div class="pf-builder">
                <div class="pf-builder__header">
                    <div class="pf-builder__title">
                        <a class="pf-icon-btn" href="${this.backToPage ? `/admin/pages/${this.backToPage}` : '/admin/forms'}"
                            aria-label="${get(this.backToPage ? 'forms.backToPage' : 'forms.back')}"
                            title="${get(this.backToPage ? 'forms.backToPage' : 'forms.back')}">${icon('arrow-left', 24)}</a>
                        ${editingName
                            ? html`<input class="pf-builder__name-input" aria-label="${get('forms.name')}" maxlength="100" .value="${form.name}"
                                @blur="${(event) => this._commitName(event.target.value)}"
                                @keydown="${(event) => { if (event.key === 'Enter') { event.target.blur(); } if (event.key === 'Escape') { this._set({ editingName: false }); } }}">`
                            : html`<h1 class="pf-builder__heading">
                                <button type="button" class="pf-builder__name" title="${get('forms.builder.rename')}"
                                    @click="${() => { this._set({ editingName: true }); requestAnimationFrame(() => this.querySelector('.pf-builder__name-input')?.focus()); }}">
                                    ${form.name} ${icon('pencil', 18)}
                                </button></h1>`}
                    </div>
                    <div class="pf-lang-tabs" role="group" aria-label="${get('forms.builder.textLanguage')}">
                        ${this._views().map(languageView => html`
                            <button type="button" class="pf-lang-tab ${languageView === view ? 'pf-lang-tab--active' : ''}" aria-pressed="${languageView === view}"
                                @click="${() => this._set({ view: languageView })}"><span class="pf-lang-tab__code">${baseLanguage(languageView).toUpperCase()}</span></button>`)}
                    </div>
                    <div class="pf-builder__header-actions">
                        <button type="button" class="pf-btn pf-btn--text" aria-pressed="${selected === FORM}"
                            @click="${() => this._set({ selected: FORM })}">${icon('settings', 18)} ${get('forms.builder.formSettings')}</button>
                        <span class="pf-builder__status" role="status">${dirty ? get('forms.builder.unsaved') : message ?? ''}</span>
                        <button type="button" class="pf-btn pf-btn--filled" ?disabled="${saving || !dirty}" @click="${() => this._save()}">
                            ${saving ? get('forms.builder.saving') : get('common.save')}
                        </button>
                    </div>
                </div>
                ${error ? html`<div class="pf-banner pf-banner--error pf-builder__error" role="alert">${error}</div>` : ''}

                <div class="pf-tabs pf-builder__steps" role="group" aria-label="${get('forms.builder.steps')}">
                    ${definition.steps.map((step, index) => html`
                        <button type="button" class="pf-tab ${step === activeStep ? 'pf-tab--active' : ''}" aria-pressed="${step === activeStep}"
                            draggable="true" @dragstart="${(event) => this._dragStart('step', index, event)}"
                            @dragover="${(event) => this._dragOver('step', event)}" @drop="${(event) => this._drop('step', index, event)}"
                            @click="${() => this._selectStep(step)}">
                            <span class="pf-tab__drag" aria-hidden="true">${icon('grip-vertical', 16)}</span>
                            ${index + 1}. ${this._anyText(step.title) || get('forms.builder.untitledStep')}
                        </button>`)}
                    <button type="button" class="pf-tab pf-tab--add" @click="${() => this._addStep()}">${icon('plus', 18)} ${get('forms.builder.addStep')}</button>
                </div>

                <div class="pf-wysiwyg">
                    <div class="pf-wysiwyg__palette" role="group" aria-labelledby="cayu-fb-palette">
                        <div class="pf-palette__title" id="cayu-fb-palette">${get('forms.builder.addField')}</div>
                        ${FIELD_TYPES.map(type => html`
                            <button type="button" class="pf-palette__btn" @click="${() => this._addField(type)}">
                                <span class="pf-palette__icon">${icon(TYPE_ICONS[type], 20)}</span>
                                <span>${get(`forms.types.${type}`)}</span>
                            </button>`)}
                    </div>
                    ${this._resizer('palette')}
                    <div class="pf-wysiwyg__preview">${this._preview()}</div>
                    ${this._resizer('editor')}
                    <aside class="pf-wysiwyg__editor" aria-label="${get('forms.builder.settings')}">${this._settings()}</aside>
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-form-builder-page', FormBuilderPage);
