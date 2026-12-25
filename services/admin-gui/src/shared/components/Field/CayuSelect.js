import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A choice from a list, with its label, hint and error (FieldElement).
 *
 * Properties besides those of FieldElement: value, options [{ value, label, lang? }] — an entry { group, options } is a
 * group of options under its name (optgroup).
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
                ${p.options.map((entry) => this._entry(entry))}
            </select>
            ${this.errorPart()}`;
    }

    /** An option, or a group of options under its name. */
    _entry(entry) {
        if (entry.options) {
            return html`<optgroup label="${entry.group}">${entry.options.map((option) => this._option(option))}</optgroup>`;
        }
        return this._option(entry);
    }

    _option(option) {
        return html`<option value="${option.value}" lang="${option.lang ?? nothing}" ?selected="${option.value === this._props.value}">${option.label}</option>`;
    }

    /** The chosen option set by hand as well: once somebody chose, the browser no longer follows the attribute "selected". */
    _render() {
        super._render();
        const options = [...this.querySelectorAll('option')];
        const chosen = options.find((option) => option.value === this._props.value);
        if (chosen) {
            chosen.selected = true;
        }
    }

    _chosen(event) {
        event.stopPropagation();
        this._props.value = event.target.value;
        this.emit(event.target.value);
    }
}

CayuSelect.defineProps(['value', 'options']);
customElements.define('cayu-select', CayuSelect);
