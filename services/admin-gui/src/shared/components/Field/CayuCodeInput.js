import { html, nothing } from '../../../libs/lit-html.js';
import FieldElement from './FieldElement.js';
import { indented, lineNumbers, lineStart } from '../../utils/codeText.js';

/**
 * A field for code (own CSS, ticket #20) with its label, hint and error (FieldElement): fixed-width font, line numbers beside it, no spell check
 * or autocorrect. Tab indents instead of leaving the field — Escape first, then Tab leaves it (said in the hint, so keyboards are not trapped).
 *
 * Properties besides those of FieldElement: value, rows. Method: goToLine(n) — focus at the start of that line (e.g. where an error is).
 * Event: field-change { value } on every key typed.
 *
 *   <cayu-code-input .label="${get('design.css.field')}" .value="${css}" rows="30"
 *       @field-change="${(event) => store.dispatch(cssTyped(event.detail.value))}"></cayu-code-input>
 */
class CayuCodeInput extends FieldElement {
    constructor() {
        super();
        Object.assign(this._props, { value: '', rows: null });
        // Escape pressed: the next Tab leaves the field as everywhere else
        this._leaving = false;
    }

    static get textAttributes() {
        return ['rows'];
    }

    focus() {
        this.querySelector('textarea')?.focus();
    }

    goToLine(line) {
        const area = this.querySelector('textarea');
        if (!area) {
            return;
        }
        const at = lineStart(area.value, line);
        area.focus();
        area.setSelectionRange(at, at);
    }

    view() {
        const p = this._props;
        return html`
            ${this.labelPart()}
            ${this.hintPart()}
            <div class="cayu-code">
                <pre class="cayu-code__lines" aria-hidden="true">${lineNumbers(p.value ?? '')}</pre>
                <textarea class="pf-input cayu-code__text" id="${this.controlId}" rows="${p.rows ?? nothing}" spellcheck="false" autocomplete="off"
                    autocapitalize="off" autocorrect="off" wrap="off" ?disabled="${p.disabled}" aria-describedby="${this.describedBy()}"
                    aria-invalid="${p.error ? 'true' : nothing}" .value="${p.value ?? ''}"
                    @input="${(event) => this._typed(event)}" @keydown="${(event) => this._key(event)}"
                    @scroll="${(event) => this._scrolled(event)}"></textarea>
            </div>
            ${this.errorPart()}`;
    }

    _key(event) {
        if (event.key === 'Escape') {
            this._leaving = true;
            return;
        }
        if (event.key !== 'Tab' || this._leaving || event.ctrlKey || event.metaKey || event.altKey) {
            this._leaving = false;
            return;
        }
        event.preventDefault();
        const area = event.target;
        const { text, start, end } = indented(area.value, area.selectionStart, area.selectionEnd, event.shiftKey);
        area.value = text;
        area.setSelectionRange(start, end);
        this._changed(text);
    }

    /** The numbers scroll with the text. */
    _scrolled(event) {
        this.querySelector('.cayu-code__lines').scrollTop = event.target.scrollTop;
    }

    _typed(event) {
        // the event of the textarea itself stops here: outside there is only field-change (the value, not the element)
        event.stopPropagation();
        this._changed(event.target.value);
    }

    _changed(value) {
        this._props.value = value;
        this._render();
        this.emit(value);
    }
}

CayuCodeInput.defineProps(['value', 'rows']);
customElements.define('cayu-code-input', CayuCodeInput);
