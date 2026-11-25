import { html, nothing, render } from '../../libs/lit-html.js';

let nextName = 0;

/**
 * <cayu-chip-group>: one choice of a few, shown as chips — real radio buttons (visually hidden), so the arrow keys move
 * the choice and screen readers hear a group of options with its name. Light DOM: the classes of the design system apply.
 *
 * Properties: label (name of the group, read out), value, options [{ value, label, icon? (a template) }].
 * Event: field-change { value } when another chip is chosen (bubbles).
 *
 *   <cayu-chip-group .label="${get('forms.delivery.title')}" .value="${kind}" .options="${options}"
 *       @field-change="${(event) => store.dispatch(kindChosen(event.detail.value))}"></cayu-chip-group>
 */
class ChipGroup extends HTMLElement {
    constructor() {
        super();
        this._props = { label: '', value: null, options: [] };
        // the radios of one group share a name: only then do the arrow keys move between them
        this._name = `cayu-chips-${++nextName}`;
    }

    connectedCallback() {
        this._render();
    }

    _chosen(event, value) {
        // the event of the radio itself stops here: outside there is only field-change
        event.stopPropagation();
        this._props.value = value;
        this._render();
        this.dispatchEvent(new CustomEvent('field-change', { detail: { value }, bubbles: true }));
    }

    _render() {
        if (!this.isConnected) {
            return;
        }
        const { label, value, options } = this._props;
        render(html`
            <div class="pf-chip-set" role="radiogroup" aria-label="${label || nothing}">
                ${options.map(option => html`
                    <label class="pf-chip cayu-chip-group__chip ${option.value === value ? 'pf-chip--selected' : ''}">
                        <input class="pf-visually-hidden" type="radio" name="${this._name}" .value="${option.value}" .checked="${option.value === value}"
                            @change="${(event) => this._chosen(event, option.value)}">
                        ${option.icon ?? ''} ${option.label}
                    </label>`)}
            </div>`, this);
    }
}

['label', 'value', 'options'].forEach((name) => {
    Object.defineProperty(ChipGroup.prototype, name, {
        get() {
            return this._props[name];
        },
        set(value) {
            this._props[name] = value;
            this._render();
        },
    });
});

customElements.define('cayu-chip-group', ChipGroup);
