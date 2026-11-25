import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';

/**
 * A file to choose (a ZIP, an export file), with its label, hint and error (FieldElement). The file itself is no data
 * for the store: it is handed on in the event, the page keeps it until it is sent.
 *
 * Properties besides those of FieldElement: accept (the kinds of file, as for <input type="file">).
 * Event: field-change { value: the File, or null when the choice was taken back }.
 *
 *   <cayu-file-field control-id="cayu-stp-zip" accept=".zip,application/zip" required .label="${get('…')}"
 *       @field-change="${(event) => this._chooseZip(event.detail.value)}"></cayu-file-field>
 */
class CayuFile extends FieldElement {
    constructor() {
        super();
        this._props.accept = null;
    }

    static get textAttributes() {
        return ['accept'];
    }

    focus() {
        this.querySelector('input')?.focus();
    }

    view() {
        const p = this._props;
        return html`
            ${this.labelPart()}
            ${this.hintPart()}
            <input class="pf-input" id="${this.controlId}" type="file" accept="${p.accept ?? nothing}" ?required="${p.required}" ?disabled="${p.disabled}"
                aria-describedby="${this.describedBy()}" aria-invalid="${p.error ? 'true' : nothing}" @change="${(event) => this._chosen(event)}">
            ${this.errorPart()}`;
    }

    _chosen(event) {
        // the event of the input itself stops here: outside there is only field-change
        event.stopPropagation();
        this.emit(event.target.files[0] ?? null);
    }
}

CayuFile.defineProps(['accept']);
customElements.define('cayu-file-field', CayuFile);
