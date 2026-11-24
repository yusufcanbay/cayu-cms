import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import DESIGN_CHOICES from '../../../../../design-system/design-choices.json' with { type: 'json' };
import { SITE_COLORS } from '../../../../../design-system/js/sitePalette.js';
import { CUSTOM, ownAccent } from '../entity/DesignDraft.js';
import { accentChosen, customColorChosen, designChanged } from '../entity/DesignSlice.js';

// the choices of the design, shared with core (checked there by DesignChoicesTest); the first is the default
const SCHEMES = DESIGN_CHOICES.scheme.values;
/** Start of the colour picker when there is no own colour yet: the Material 3 default. */
const CUSTOM_START = '#6750a4';

/*
 * The colours of the design page: main colour (preset or own), colour mood, accent colour. Native radio buttons, so
 * arrow keys and screen readers work without extra code; every choice goes to the store (entity/DesignSlice.js).
 */

/**
 * Last swatch: an own colour. Its dot is the browser's colour picker (a click opens it); on top of it lies the primary
 * colour the website really gets. The radio selects it again after another colour was chosen.
 */
function customSwatch(design) {
    const selected = design.color === CUSTOM;
    const color = design.customColor ?? CUSTOM_START;
    return html`
        <div class="cayu-swatch cayu-swatch--custom ${selected ? 'cayu-swatch--selected' : ''}">
            <span class="cayu-swatch__custom">
                <input class="cayu-swatch__picker" type="color" .value="${color}"
                    aria-label="${get('design.customColorPick')}" title="${get('design.customColorPick')}"
                    @change="${(event) => store.dispatch(customColorChosen(event.target.value))}">
                ${design.customColor
                    ? html`<span class="cayu-swatch__dot cayu-swatch__shown" aria-hidden="true"></span>`
                    : html`<span class="cayu-swatch__plus" aria-hidden="true">+</span>`}
            </span>
            <label class="cayu-swatch__name">
                <input class="pf-visually-hidden" type="radio" name="color" value="${CUSTOM}" .checked="${selected}"
                    @change="${() => store.dispatch(customColorChosen(color))}">
                ${get('colors.custom')}
            </label>
        </div>`;
}

/** Last accent swatch: an own accent colour with the browser's colour picker, like the own main colour. */
function customAccentSwatch(design) {
    const own = ownAccent(design);
    let color = CUSTOM_START;
    if (own) {
        color = design.accentColor;
    }
    return html`
        <div class="cayu-swatch cayu-swatch--custom ${own ? 'cayu-swatch--selected' : ''}">
            <span class="cayu-swatch__custom">
                <input class="cayu-swatch__picker" type="color" .value="${color}"
                    aria-label="${get('design.accentPick')}" title="${get('design.accentPick')}"
                    @change="${(event) => store.dispatch(accentChosen(event.target.value))}">
                ${own ? '' : html`<span class="cayu-swatch__plus" aria-hidden="true">+</span>`}
            </span>
            <span class="cayu-swatch__name">${get('colors.custom')}</span>
        </div>`;
}

/** The main colour: the preset ones (each shown in the chosen mood) and an own one. */
export function mainColors(design, colors) {
    const scheme = design.scheme ?? SCHEMES[0];
    return html`
        <fieldset class="cayu-design__group">
            <legend class="pf-section__title">${get('design.color')}</legend>
            <p class="pf-hint">${get('design.colorHint')}</p>
            <div class="cayu-swatches">
                ${colors.map(color => html`
                    <label class="cayu-swatch ${color === design.color ? 'cayu-swatch--selected' : ''}" title="${get(`colors.${color}`)}">
                        <input class="pf-visually-hidden" type="radio" name="color" .value="${color}" .checked="${color === design.color}"
                            @change="${() => store.dispatch(designChanged({ key: 'color', value: color }))}">
                        <span class="cayu-swatch__dot cayu-swatch--${color}-${scheme}" aria-hidden="true"></span>
                        <span class="cayu-swatch__name">${get(`colors.${color}`)}</span>
                    </label>`)}
                ${customSwatch(design)}
            </div>
        </fieldset>`;
}

/** The colour mood; computed colours (own or with an accent) are drawn by the page as variables (data-scheme). */
export function colorMoods(design, radios) {
    let computed = false;
    if (design.color === CUSTOM || design.accentColor) {
        computed = true;
    }
    return html`
        <fieldset class="cayu-design__group">
            <legend class="pf-section__title">${get('design.scheme')}</legend>
            <p class="pf-hint">${get('design.schemeHint')}</p>
            <div class="cayu-choices">
                ${radios('scheme', SCHEMES, design.scheme ?? SCHEMES[0], (scheme) => html`
                    <span class="cayu-scheme-sketch cayu-scheme--${design.color}-${scheme}" aria-hidden="true"
                        data-scheme="${computed ? scheme : ''}">
                        <span></span><span></span><span></span>
                    </span>
                    <span class="cayu-choice__label">${get(`design.schemes.${scheme}.name`)}</span>
                    <span class="pf-hint pf-hint--small">${get(`design.schemes.${scheme}.description`)}</span>`)}
            </div>
        </fieldset>`;
}

/** The accent colour: automatic (from the main colour), a preset one or an own one. */
export function accentColors(design) {
    return html`
        <fieldset class="cayu-design__group">
            <legend class="pf-section__title">${get('design.accent')}</legend>
            <p class="pf-hint">${get('design.accentHint')}</p>
            <div class="cayu-swatches">
                <label class="cayu-swatch ${design.accentColor ? '' : 'cayu-swatch--selected'}">
                    <input class="pf-visually-hidden" type="radio" name="accent" value="" .checked="${!design.accentColor}"
                        @change="${() => store.dispatch(accentChosen(null))}">
                    <span class="cayu-swatch__dot cayu-swatch__dot--auto" aria-hidden="true"></span>
                    <span class="cayu-swatch__name">${get('design.accentAuto')}</span>
                </label>
                ${SITE_COLORS.map(({ key, seed }) => html`
                    <label class="cayu-swatch ${design.accentColor === seed ? 'cayu-swatch--selected' : ''}" title="${get(`colors.${key}`)}">
                        <input class="pf-visually-hidden" type="radio" name="accent" .value="${seed}" .checked="${design.accentColor === seed}"
                            @change="${() => store.dispatch(accentChosen(seed))}">
                        <span class="cayu-swatch__dot cayu-swatch--${key}-brand" aria-hidden="true"></span>
                        <span class="cayu-swatch__name">${get(`colors.${key}`)}</span>
                    </label>`)}
                ${customAccentSwatch(design)}
            </div>
        </fieldset>`;
}
