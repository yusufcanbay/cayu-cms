import { html, render, nothing } from '../../libs/lit-html.js';
import { icon } from '../icons.js';
import { filterOptions, labelOf } from '../utils/comboboxFilter.js';

/** How long after losing the focus the list closes (milliseconds): the focus may come straight back. */
const CLOSE_DELAY = 150;

let nextId = 1;

/*
 * Dropdown and autocomplete in one (taken from Praxisflow): a click into the field or on the arrow shows every
 * option, typing filters them (label and sublabel). Only an option can be chosen, no free text — leaving the field
 * without a pick shows the chosen option again, so a half-typed name never counts as a choice.
 * May sit inside a <label>: clicks on the options and the arrow do not reach it (the label would click the input and
 * open the list again).
 *
 * JS properties:
 *   options     — Array<{ value: string, label: string, sublabel?: string }>
 *   value       — the chosen option's value ('' = the option with value '' or none)
 *   name        — name of the input (forms, tests)
 *   describedBy — ids of hint texts next to the field (read after its name, not as part of it)
 *   label       — accessible name (also inside a <label>: its hints and the open list would join the name)
 *   placeholder, emptyText (shown when typing matches nothing), disabled
 *   small       — compact like pf-input--small (form builder)
 *
 * Custom events (bubble):
 *   combobox-change → detail: { value: string }
 */
class CayuCombobox extends HTMLElement {
    constructor() {
        super();
        this._options      = [];
        this._value        = '';
        this._name         = '';
        this._label        = '';
        this._describedBy  = '';
        this._placeholder  = '';
        this._emptyText    = '';
        this._disabled     = false;
        this._small        = false;
        this._query        = null;
        this._open         = false;
        this._focusedIndex = -1;
        this._keepSelection = false;
        this._pointerDown   = false;
        this._listId       = `pf-combobox-${nextId++}`;
    }

    set options(options)         { this._options = options ?? []; this._render(); }
    set value(value)             { this._value = value ?? ''; this._query = null; this._render(); }
    get value()                  { return this._value; }
    set name(name)               { this._name = name ?? ''; this._render(); }
    set label(label)             { this._label = label ?? ''; this._render(); }
    set describedBy(ids)         { this._describedBy = ids ?? ''; this._render(); }
    set placeholder(placeholder) { this._placeholder = placeholder ?? ''; this._render(); }
    set emptyText(emptyText)     { this._emptyText = emptyText ?? ''; this._render(); }
    set disabled(disabled)       { this._disabled = !!disabled; this._render(); }
    set small(small)             { this._small = !!small; this._render(); }

    connectedCallback() {
        this._render();
    }

    get _shown() {
        return filterOptions(this._options, this._query ?? '');
    }

    _show() {
        if (this._disabled) {
            return;
        }
        this._open = true;
        this._focusedIndex = -1;
        this._render();
    }

    _hide() {
        this._open = false;
        this._query = null;
        this._focusedIndex = -1;
        this._render();
    }

    _onInput(event) {
        this._query = event.target.value;
        this._open = true;
        this._focusedIndex = -1;
        this._render();
    }

    // Focus selects the text so typing replaces it — Safari drops that selection on the mouseup of the same click,
    // so only a focus that comes from that mousedown keeps it (not Tab, not the arrow)
    _onFocus(event) {
        event.target.select();
        this._keepSelection = this._pointerDown;
        this._show();
    }

    _onMouseDown() {
        this._pointerDown = true;
        setTimeout(() => { this._pointerDown = false; }, 0);
    }

    _onMouseUp(event) {
        if (this._keepSelection) {
            event.preventDefault();
            this._keepSelection = false;
        }
    }

    _onKeyDown(event) {
        this._keepSelection = false;
        const shown = this._shown;
        if (event.key === 'ArrowDown') {
            event.preventDefault();
            this._open = true;
            this._focusedIndex = Math.min(this._focusedIndex + 1, shown.length - 1);
            this._render();
            this._scrollFocused();
        } else if (event.key === 'ArrowUp') {
            event.preventDefault();
            this._focusedIndex = Math.max(this._focusedIndex - 1, 0);
            this._render();
            this._scrollFocused();
        } else if (event.key === 'Enter' && this._open && this._focusedIndex >= 0) {
            event.preventDefault();
            this._choose(shown[this._focusedIndex]);
        } else if (event.key === 'Escape') {
            this._hide();
        }
    }

    _scrollFocused() {
        this.querySelectorAll('.pf-combobox__option')[this._focusedIndex]?.scrollIntoView?.({ block: 'nearest' });
    }

    _choose(option) {
        if (!option) {
            return;
        }
        this._value = option.value;
        this._hide();
        this.dispatchEvent(new CustomEvent('combobox-change', { detail: { value: option.value }, bubbles: true, composed: true }));
    }

    // After a click on an option (mousedown keeps the focus, but be safe). Only if the focus is still away by then: someone who
    // came straight back (e.g. after Enter in the next field) keeps the list and what they typed
    _onBlur() {
        setTimeout(() => {
            if (!this.contains(document.activeElement)) {
                this._hide();
            }
        }, CLOSE_DELAY);
    }

    _toggle() {
        if (this._open) {
            this._hide();
        } else {
            // Still focused after a pick (the mousedown keeps the focus) → focus() fires no focus event: open here
            this.querySelector('input')?.focus();
            this._show();
        }
    }

    _render() {
        const shown = this._open ? this._shown : [];
        const text = this._query ?? labelOf(this._options, this._value);
        const focusedId = this._focusedIndex >= 0 ? `${this._listId}-${this._focusedIndex}` : '';
        render(html`
            <div class="pf-combobox ${this._open ? 'pf-combobox--open' : ''} ${this._small ? 'pf-combobox--small' : ''}">
                <input class="pf-input pf-combobox__input ${this._small ? 'pf-input--small' : ''}" type="text" name="${this._name}"
                    role="combobox" autocomplete="off"
                    aria-label="${this._label || nothing}" aria-autocomplete="list"
                    aria-describedby="${this._describedBy || nothing}"
                    aria-expanded="${String(this._open)}" aria-controls="${this._open ? this._listId : nothing}"
                    aria-activedescendant="${focusedId || nothing}"
                    .value="${text}"
                    placeholder="${this._placeholder}"
                    ?disabled="${this._disabled}"
                    @mousedown="${() => this._onMouseDown()}"
                    @focus="${(event) => this._onFocus(event)}"
                    @mouseup="${(event) => this._onMouseUp(event)}"
                    @click="${() => this._show()}"
                    @input="${(event) => this._onInput(event)}"
                    @keydown="${(event) => this._onKeyDown(event)}"
                    @blur="${() => this._onBlur()}">
                <button class="pf-combobox__toggle" type="button" tabindex="-1" aria-hidden="true" ?disabled="${this._disabled}"
                    @mousedown="${(event) => event.preventDefault()}"
                    @click="${(event) => { event.preventDefault(); this._toggle(); }}">
                    ${icon('chevron-down', 20)}
                </button>
                ${this._open ? html`
                    <ul class="pf-combobox__list" id="${this._listId}" role="listbox">
                        ${shown.length === 0 && this._emptyText ? html`<li class="pf-combobox__empty">${this._emptyText}</li>` : ''}
                        ${shown.map((option, index) => html`
                            <li class="pf-combobox__option ${index === this._focusedIndex ? 'pf-combobox__option--focused' : ''} ${option.value === this._value ? 'pf-combobox__option--selected' : ''}"
                                id="${this._listId}-${index}" role="option" aria-selected="${String(option.value === this._value)}"
                                @mousedown="${(event) => event.preventDefault()}"
                                @click="${(event) => { event.preventDefault(); this._choose(option); }}">
                                <span class="pf-combobox__label">${option.label}</span>
                                ${option.sublabel ? html`<span class="pf-combobox__sublabel">${option.sublabel}</span>` : ''}
                            </li>
                        `)}
                    </ul>
                ` : ''}
            </div>
        `, this);
    }
}

customElements.define('cayu-combobox', CayuCombobox);
export default CayuCombobox;
