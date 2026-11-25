import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A text of several lines with its label, hint and error (FieldElement).
 *
 * Properties besides those of FieldElement: value, rows, maxlength.
 * Events: field-change { value } on every key typed; field-commit { value } when the field is left changed.
 *
 *   <cayu-textarea .label="${get('forms.successMessage')}" .value="${text}" rows="3" maxlength="500"
 *       @field-change="${(event) => store.dispatch(textTyped(event.detail.value))}"></cayu-textarea>
 */
class CayuTextarea extends FieldElement {
    constructor() {
        super();
        Object.assign(this._props, { value: '', rows: null, maxlength: null });
    }

    static get textAttributes() {
        return ['rows', 'maxlength'];
    }

    focus() {
        this.querySelector('textarea')?.focus();
    }

    view() {
        const p = this._props;
        return html`
            ${this.labelPart()}
            ${this.hintPart()}
            <textarea class="pf-input pf-input--textarea" id="${this.controlId}" rows="${p.rows ?? nothing}" maxlength="${p.maxlength ?? nothing}"
                ?required="${p.required}" ?disabled="${p.disabled}" aria-describedby="${this.describedBy()}" aria-invalid="${p.error ? 'true' : nothing}"
                .value="${p.value ?? ''}" @input="${(event) => this._typed(event)}" @change="${(event) => this._committed(event)}"></textarea>
            ${this.errorPart()}`;
    }

    _typed(event) {
        // the event of the textarea itself stops here: outside there is only field-change (the value, not the element)
        event.stopPropagation();
        this._props.value = event.target.value;
        this.emit(event.target.value);
    }

    _committed(event) {
        event.stopPropagation();
        this.emitCommit(event.target.value);
    }
}

CayuTextarea.defineProps(['value', 'rows', 'maxlength']);
customElements.define('cayu-textarea', CayuTextarea);
