import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorCode } from '../../../shared/services/Action.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { baseLanguage, isEasy, pageTitle, siteViews } from '../../../shared/utils/views.js';
import { loadPages, loadSite } from '../../pages/control/PageControl.js';
import { AUTOCOMPLETE, FIELD_TYPES, deleteForm, loadForm, nextId, saveForm } from '../control/FormControl.js';

/**
 * Edit a form: name, recipient, privacy page for the consent, fields (type, label per language, required,
 * autocomplete, options), button text and thank-you text. Saved as a whole.
 */
class FormEditPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, form: null, site: null, pages: [], dirty: false, message: null, error: null };
    }

    onBeforeEnter(location) {
        this.formId = location.params.id;
    }

    connectedCallback() {
        super.connectedCallback();
        Promise.all([loadForm(this.formId), loadSite(), loadPages()])
            .then(([form, site, pages]) => this._set({ loading: false, form, site, pages: pages.filter(p => p.type === 'PAGE') }))
            .catch(() => this._set({ loading: false, error: get('errors.load') }));
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    _change(mutate) {
        mutate(this.state.form);
        this._set({ dirty: true, message: null });
    }

    _views() {
        // easy-language texts fall back to their language — only real languages get inputs
        return siteViews(this.state.site).filter(view => !isEasy(view));
    }

    _viewLabel(view) {
        return baseLanguage(view).toUpperCase();
    }

    async _save(e) {
        e.preventDefault();
        const { form } = this.state;
        try {
            const saved = await saveForm(form.id, { name: form.name, recipientEmail: form.recipientEmail, definition: form.definition });
            this._set({ form: saved, dirty: false, message: get('forms.saved'), error: null });
        } catch (err) {
            const code = errorCode(err);
            this._set({ error: code === 'form.invalid' ? get('forms.invalid') : get('errors.invalidInput') });
        }
    }

    async _delete() {
        if (!await confirmDialog({ title: get('forms.deleteTitle'), text: get('forms.deleteText', { name: this.state.form.name }),
            confirmLabel: get('pages.delete.confirm'), danger: true })) {
            return;
        }
        try {
            await deleteForm(this.state.form.id);
            location.assign('/admin/forms');
        } catch (err) {
            this._set({ error: errorCode(err) === 'form.inUse' ? get('errors.form.inUse') : get('errors.generic') });
        }
    }

    /** One input per language for a text map like {"de": "...", "en": "..."}. */
    _texts(idPrefix, label, texts, onInput, maxLength = 200) {
        return html`
            <div class="cayu-menu__labels">
                ${this._views().map(view => html`
                    <div class="pf-field">
                        <label class="pf-field__label" for="${idPrefix}-${view}">${label} ${this._viewLabel(view)}</label>
                        <input class="pf-input" id="${idPrefix}-${view}" maxlength="${maxLength}" .value="${texts?.[view] ?? ''}"
                            @input="${(e) => onInput(view, e.target.value)}">
                    </div>`)}
            </div>`;
    }

    _setText(holder, key, view, value) {
        this._change(() => {
            holder[key] = holder[key] ?? {};
            if (value.trim()) {
                holder[key][view] = value;
            } else {
                delete holder[key][view];
            }
        });
    }

    _field(field, index, count) {
        const id = `cayu-form-field-${index}`;
        const fields = this.state.form.definition.fields;
        return html`
            <li class="cayu-panel__item">
                <div class="cayu-panel__item-header">
                    <span class="cayu-panel__item-title">${get('forms.field', { number: index + 1 })}</span>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === 0}"
                        aria-label="${get('editor.entryUp', { number: index + 1 })}"
                        @click="${() => this._change(() => fields.splice(index - 1, 0, fields.splice(index, 1)[0]))}">↑</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small" ?disabled="${index === count - 1}"
                        aria-label="${get('editor.entryDown', { number: index + 1 })}"
                        @click="${() => this._change(() => fields.splice(index + 1, 0, fields.splice(index, 1)[0]))}">↓</button>
                    <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger" ?disabled="${count === 1}"
                        aria-label="${get('editor.entryRemove', { number: index + 1 })}"
                        @click="${() => this._change(() => fields.splice(index, 1))}">✕</button>
                </div>
                <div class="cayu-menu__row">
                    <div class="pf-field">
                        <label class="pf-field__label" for="${id}-type">${get('forms.type')}</label>
                        <select class="pf-input pf-input--select" id="${id}-type"
                            @change="${(e) => this._change(() => {
                                field.type = e.target.value;
                                if (field.type === 'select' && !field.options?.length) {
                                    field.options = [{ value: 'option-1', label: {} }];
                                }
                                if (field.type !== 'select') { delete field.options; }
                                if (!['text', 'textarea'].includes(field.type)) { delete field.maxLength; }
                            })}">
                            ${FIELD_TYPES.map(type => html`<option value="${type}" ?selected="${type === field.type}">${get(`forms.types.${type}`)}</option>`)}
                        </select>
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="${id}-autocomplete">${get('forms.autocomplete')}</label>
                        <select class="pf-input pf-input--select" id="${id}-autocomplete"
                            @change="${(e) => this._change(() => { if (e.target.value) { field.autocomplete = e.target.value; } else { delete field.autocomplete; } })}">
                            <option value="" ?selected="${!field.autocomplete}">—</option>
                            ${AUTOCOMPLETE.map(value => html`<option value="${value}" ?selected="${value === field.autocomplete}">${get(`forms.autocompleteOptions.${value}`)}</option>`)}
                        </select>
                    </div>
                </div>
                ${this._texts(`${id}-label`, get('forms.label'), field.label, (view, value) => this._setText(field, 'label', view, value))}
                <label class="pf-checkbox">
                    <input class="pf-checkbox__input" type="checkbox" .checked="${field.required === true}"
                        @change="${(e) => this._change(() => { field.required = e.target.checked; })}">
                    <span class="pf-checkbox__box" aria-hidden="true"></span>
                    <span class="pf-checkbox__label">${get('forms.required')}</span>
                </label>
                ${field.type === 'select' ? html`
                    <fieldset class="cayu-panel__list">
                        <legend class="pf-field__label">${get('forms.options')}</legend>
                        ${field.options.map((option, optionIndex) => html`
                            <div class="cayu-forms__option">
                                ${this._texts(`${id}-option-${optionIndex}`, get('forms.option', { number: optionIndex + 1 }), option.label,
                                    (view, value) => this._setText(option, 'label', view, value))}
                                <button type="button" class="pf-icon-btn pf-icon-btn--small pf-icon-btn--danger" ?disabled="${field.options.length === 1}"
                                    aria-label="${get('forms.optionRemove', { number: optionIndex + 1 })}"
                                    @click="${() => this._change(() => field.options.splice(optionIndex, 1))}">✕</button>
                            </div>`)}
                        <button type="button" class="pf-btn pf-btn--outlined"
                            @click="${() => this._change(() => field.options.push({ value: nextId(field.options, 'option'), label: {} }))}">${get('forms.optionAdd')}</button>
                    </fieldset>` : ''}
            </li>`;
    }

    view() {
        const { loading, form, pages, site, dirty, message, error } = this.state;
        if (loading) {
            return html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`;
        }
        if (!form) {
            return html`<div class="pf-page"><div class="pf-banner pf-banner--error" role="alert">${error}</div></div>`;
        }
        const definition = form.definition;
        return html`
            <form class="pf-page pf-page--narrow" @submit="${(e) => this._save(e)}">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <a class="pf-icon-btn" href="/admin/forms" aria-label="${get('forms.back')}" title="${get('forms.back')}">${icon('arrow-left')}</a>
                        <h1 class="pf-page__title">${form.name}</h1>
                    </div>
                    <div class="pf-page__actions">
                        <button type="button" class="pf-btn pf-btn--danger" @click="${() => this._delete()}">${get('pages.delete.confirm')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${!dirty}">${get('common.save')}</button>
                    </div>
                </div>
                <div aria-live="polite">${message ? html`<div class="pf-banner pf-banner--success">${message}</div>` : ''}</div>
                ${error ? html`<div class="pf-banner pf-banner--error" role="alert">${error}</div>` : ''}

                <section class="pf-card pf-section" aria-labelledby="cayu-form-general">
                    <h2 class="pf-section__title" id="cayu-form-general">${get('forms.general')}</h2>
                    <div class="cayu-menu__row">
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-form-name">${get('forms.name')}</label>
                            <span class="pf-field__hint" id="cayu-form-name-hint">${get('forms.nameHint')}</span>
                            <input class="pf-input" id="cayu-form-name" required maxlength="100" aria-describedby="cayu-form-name-hint"
                                .value="${form.name}" @input="${(e) => this._change(f => { f.name = e.target.value; })}">
                        </div>
                        <div class="pf-field">
                            <label class="pf-field__label" for="cayu-form-recipient">${get('forms.recipient')}</label>
                            <span class="pf-field__hint" id="cayu-form-recipient-hint">${get('forms.recipientHint')}</span>
                            <input class="pf-input" id="cayu-form-recipient" type="email" required maxlength="254"
                                aria-describedby="cayu-form-recipient-hint"
                                .value="${form.recipientEmail}" @input="${(e) => this._change(f => { f.recipientEmail = e.target.value; })}">
                        </div>
                    </div>
                    <div class="pf-field">
                        <label class="pf-field__label" for="cayu-form-consent">${get('forms.privacyPage')}</label>
                        <span class="pf-field__hint" id="cayu-form-consent-hint">${get('forms.privacyPageHint')}</span>
                        <select class="pf-input pf-input--select" id="cayu-form-consent" aria-describedby="cayu-form-consent-hint"
                            @change="${(e) => this._change(() => { if (e.target.value) { definition.consentPageId = e.target.value; } else { delete definition.consentPageId; } })}">
                            <option value="" ?selected="${!definition.consentPageId}">—</option>
                            ${pages.map(page => html`<option value="${page.id}" ?selected="${page.id === definition.consentPageId}">${pageTitle(page, site.defaultLanguage)}</option>`)}
                        </select>
                    </div>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-form-fields">
                    <h2 class="pf-section__title" id="cayu-form-fields">${get('forms.fields')}</h2>
                    <p class="pf-field__hint">${get('forms.consentAlways')}</p>
                    <ol class="cayu-menu__list" role="list">
                        ${definition.fields.map((field, index) => this._field(field, index, definition.fields.length))}
                    </ol>
                    <div class="pf-section__actions">
                        <button type="button" class="pf-btn pf-btn--outlined"
                            @click="${() => this._change(() => definition.fields.push({ id: nextId(definition.fields, 'feld'), type: 'text', label: {}, required: false }))}">
                            ${get('forms.fieldAdd')}</button>
                    </div>
                </section>

                <section class="pf-card pf-section" aria-labelledby="cayu-form-texts">
                    <h2 class="pf-section__title" id="cayu-form-texts">${get('forms.texts')}</h2>
                    ${this._texts('cayu-form-submit', get('forms.submitLabel'), definition.submitLabel,
                        (view, value) => this._setText(definition, 'submitLabel', view, value), 60)}
                    ${this._texts('cayu-form-success', get('forms.successMessage'), definition.successMessage,
                        (view, value) => this._setText(definition, 'successMessage', view, value), 500)}
                    <p class="pf-field__hint">${get('forms.textsHint')}</p>
                </section>
            </form>
        `;
    }
}

customElements.define('cayu-form-edit-page', FormEditPage);
