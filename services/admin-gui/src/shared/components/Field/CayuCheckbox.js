import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A checkbox with its label beside it and a hint below (FieldElement); the label is the clickable text.
 *
 * Properties besides those of FieldElement: checked.
 * Event: field-change { value: true/false } when ticked or unticked.
 *
 *   <cayu-checkbox .label="${get('settings.searchEngines')}" .hint="${get('settings.searchEnginesHint')}"
 *       .checked="${form.searchEngines}" @field-change="${(event) => { form.searchEngines = event.detail.value; }}"></cayu-checkbox>
 */
class CayuCheckbox extends FieldElement {
    constructor() {
        super();
        this._props.checked = false;
    }

    view() {
        const p = this._props;
        return html`
            <label class="pf-checkbox">
                <input class="pf-checkbox__input" type="checkbox" id="${this.controlId}" .checked="${p.checked}" ?required="${p.required}"
                    ?disabled="${p.disabled}" aria-describedby="${this.describedBy()}" aria-invalid="${p.error ? 'true' : nothing}"
                    @change="${(event) => this._ticked(event)}">
                <span class="pf-checkbox__box" aria-hidden="true"></span>
                <span class="pf-checkbox__label">${p.label}</span>
            </label>
            ${this.hintPart()}
            ${this.errorPart()}`;
    }

    /** The tick set by hand as well: lit-html leaves out a value it set before, also when a click changed the box since. */
    _render() {
        super._render();
        const box = this.querySelector('input');
        if (box) {
            box.checked = Boolean(this._props.checked);
        }
    }

    _ticked(event) {
        event.stopPropagation();
        this._props.checked = event.target.checked;
        this.emit(event.target.checked);
    }
}

CayuCheckbox.defineProps(['checked']);
customElements.define('cayu-checkbox', CayuCheckbox);
