import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A choice from a list, with its label, hint and error (FieldElement).
 *
 * Properties besides those of FieldElement: value, options [{ value, label, lang? }].
 * Event: field-change { value } when another option is chosen.
 *
 *   <cayu-select .label="${get('audit.filter.action')}" .value="${action}" .options="${options}"
 *       @field-change="${(event) => this._change(event.detail.value)}"></cayu-select>
 */
class CayuSelect extends FieldElement {
    constructor() {
        super();
        Object.assign(this._props, { value: '', options: [] });
    }

    view() {
        const p = this._props;
        let size = '';
        if (p.small) {
            size = ' pf-input--small';
        }
        return html`
            ${this.labelPart()}
            ${this.hintPart()}
            <select class="pf-input pf-input--select${size}" id="${this.controlId}" ?required="${p.required}" ?disabled="${p.disabled}"
                aria-describedby="${this.describedBy()}" aria-invalid="${p.error ? 'true' : nothing}" @change="${(event) => this._chosen(event)}">
                ${p.options.map((option) => html`
                    <option value="${option.value}" lang="${option.lang ?? nothing}" ?selected="${option.value === p.value}">${option.label}</option>`)}
            </select>
            ${this.errorPart()}`;
    }

    _chosen(event) {
        event.stopPropagation();
        this._props.value = event.target.value;
        this.emit(event.target.value);
    }
}

CayuSelect.defineProps(['value', 'options']);
customElements.define('cayu-select', CayuSelect);
