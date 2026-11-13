import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { loadPages, loadWebsitePreview } from '../../pages/control/PageControl.js';
import { loadColors, loadDesign, loadHomePage, loadSite, loadThemes, saveDesign } from '../../settings/control/SettingsControl.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import DESIGN_CHOICES from '../../../../../design-system/design-choices.json' with { type: 'json' };
import { SITE_COLORS, markColor, paletteFailures, palettes } from '../../../../../design-system/js/sitePalette.js';
import { pageOfLink } from '../control/PreviewLinks.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { keepInPreview } from '../../../shared/utils/previewFrame.js';

// the choices of the design, shared with core (checked there by DesignChoicesTest); the first is the default
const NAVS = DESIGN_CHOICES.nav.values;
const SCHEMES = DESIGN_CHOICES.scheme.values;
const BACKGROUNDS = DESIGN_CHOICES.background.values;
const CORNERS = DESIGN_CHOICES.corners.values;
const PORTRAITS = DESIGN_CHOICES.portraits.values;
const FOOTERS = DESIGN_CHOICES.footer.values;
const WIDTHS = DESIGN_CHOICES.width.values;
const FONTS = DESIGN_CHOICES.font.values;
/** Start of the colour picker when there is no own colour yet: the Material 3 default. */
const CUSTOM_START = '#6750a4';

/**
 * Look of the website: theme, colour palette (all checked for contrast), navigation, corners, photos of people, font, logo — with a preview
 * of the home page. Native radio buttons, so arrow keys and screen readers work without extra code.
 */
class DesignPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, design: null, colors: [], themes: [], site: null, previewPage: null, saving: false, message: null,
            error: null };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    async _load() {
        const [design, colors, themes, site, home, pages] = await Promise.all([loadDesign(), loadColors(), loadThemes(), loadSite(),
            loadHomePage(), loadPages()]);
        const previewPage = pages.find(page => page.id === home.pageId) ?? pages[0] ?? null;
        const previewView = previewPage?.translations[site.defaultLanguage] ? site.defaultLanguage
            : Object.keys(previewPage?.translations ?? {})[0];
        this._set({ loading: false, design, colors, themes, site, pages, home: home.pageId, previewPage, previewView });
        await this._refreshPreview();
    }

    async _refreshPreview() {
        const { previewPage, previewView } = this.state;
        const frame = this.querySelector('.cayu-design__frame');
        if (!frame || !previewPage) {
            return;
        }
        if (!frame.dataset.wired) {
            frame.dataset.wired = 'true';
            frame.addEventListener('load', () => this._stayInPreview(frame.contentDocument));
        }
        frame.srcdoc = await loadWebsitePreview(previewPage.id, previewView);
    }

    /**
     * The preview shows the website, not the real one: a link to one of its pages opens that page here (with the design
     * as it is set), every other link and every form stay where they are.
     */
    _stayInPreview(doc) {
        keepInPreview(doc, (href) => this._openInPreview(href));
    }

    _openInPreview(href) {
        const { site, pages, home } = this.state;
        const found = pageOfLink(href, pages, home, site);
        if (found) {
            this._set({ previewPage: found.page, previewView: found.view });
            this._refreshPreview();
        }
    }

    _change(key, value) {
        const before = this.state.design[key];
        this.state.design[key] = value;
        // another main colour with an accent colour: its palettes are computed anew
        if (key === 'color' && this.state.design.accentColor && !this._compute()) {
            this.state.design[key] = before;
        }
        this._set({ message: null });
    }

    /**
     * Palettes computed here — the same code as for the preset colours, every variant also in high contrast and with
     * the surfaces of every background — for an own colour or an accent colour; checked for contrast here and again
     * by the server. False (and a message) when a pair is too weak.
     */
    _compute(changes = {}) {
        const design = { ...this.state.design, ...changes };
        const seed = design.color === 'custom' ? design.customColor : SITE_COLORS.find(color => color.key === design.color)?.seed;
        if (!seed || (design.color !== 'custom' && !design.accentColor)) {
            Object.assign(this.state.design, changes);
            return true;
        }
        const computed = palettes(seed, design.accentColor ?? null);
        if (paletteFailures(computed).length) {
            this._set({ message: null, error: get('errors.design.lowContrast') });
            return false;
        }
        Object.assign(this.state.design, changes, { customPalettes: computed });
        this._set({ error: null });
        return true;
    }

    /** An own colour: chosen with the picker, its palettes computed and checked. */
    _chooseCustom(color) {
        if (this._compute({ color: 'custom', customColor: color })) {
            this._set({ message: null });
        }
    }

    /** A second colour for the accent tiles (null = automatic, from the main colour). */
    _chooseAccent(color) {
        if (this._compute({ accentColor: color })) {
            this._set({ message: null });
        }
    }

    /**
     * The own colour's dot and the sketches of the colour mood show its palettes — computed colours, so set as
     * variables.
     */
    afterViewUpdate() {
        const { design } = this.state;
        const shown = this.querySelector('.cayu-swatch__shown');
        const variant = design?.scheme ?? SCHEMES[0];
        const current = design?.customPalettes?.[variant];
        if (shown && current) {
            shown.style.setProperty('--cayu-swatch-color', markColor(variant, current));
        }
        this.querySelectorAll('.cayu-scheme-sketch[data-scheme]').forEach((sketch) => {
            const colors = design?.customPalettes?.[sketch.dataset.scheme];
            if (colors) {
                const shades = [markColor(sketch.dataset.scheme, colors), colors.secondaryContainer, colors.tertiaryContainer];
                shades.forEach((shade, index) => sketch.style.setProperty(`--cayu-scheme-${index + 1}`, shade));
            }
        });
    }

    async _chooseLogo() {
        const id = await pickMedia({ language: this.state.site.defaultLanguage });
        if (id) {
            this._change('logoId', id);
        }
    }

    async _save(event) {
        event.preventDefault();
        this._set({ saving: true, message: null, error: null });
        try {
            const design = await saveDesign(this.state.design);
            this._set({ saving: false, design, message: get('design.saved') });
            await this._refreshPreview();
        } catch (err) {
            this._set({ saving: false, error: errorText(err) });
        }
    }

    _radios(name, values, current, render) {
        return values.map(value => html`
            <label class="cayu-choice ${value === current ? 'cayu-choice--selected' : ''}">
                <input class="pf-visually-hidden" type="radio" name="${name}" .value="${value}" .checked="${value === current}"
                    @change="${() => this._change(name, value)}">
                ${render(value)}
            </label>`);
    }

    /**
     * Last swatch: an own colour. Its dot is the browser's colour picker (a click opens it); on top of it lies the primary
     * colour the website really gets. The radio selects it again after another colour was chosen.
     */
    _customSwatch() {
        const { design } = this.state;
        const selected = design.color === 'custom';
        const color = design.customColor ?? CUSTOM_START;
        return html`
            <div class="cayu-swatch cayu-swatch--custom ${selected ? 'cayu-swatch--selected' : ''}">
                <span class="cayu-swatch__custom">
                    <input class="cayu-swatch__picker" type="color" .value="${color}"
                        aria-label="${get('design.customColorPick')}" title="${get('design.customColorPick')}"
                        @change="${(event) => this._chooseCustom(event.target.value)}">
                    ${design.customColor
                        ? html`<span class="cayu-swatch__dot cayu-swatch__shown" aria-hidden="true"></span>`
                        : html`<span class="cayu-swatch__plus" aria-hidden="true">+</span>`}
                </span>
                <label class="cayu-swatch__name">
                    <input class="pf-visually-hidden" type="radio" name="color" value="custom" .checked="${selected}"
                        @change="${() => this._chooseCustom(color)}">
                    ${get('colors.custom')}
                </label>
            </div>`;
    }

    /** Last accent swatch: an own accent colour with the browser's colour picker, like the own main colour. */
    _customAccentSwatch() {
        const { design } = this.state;
        const own = design.accentColor && !SITE_COLORS.some(({ seed }) => seed === design.accentColor);
        const color = own ? design.accentColor : CUSTOM_START;
        return html`
            <div class="cayu-swatch cayu-swatch--custom ${own ? 'cayu-swatch--selected' : ''}">
                <span class="cayu-swatch__custom">
                    <input class="cayu-swatch__picker" type="color" .value="${color}"
                        aria-label="${get('design.accentPick')}" title="${get('design.accentPick')}"
                        @change="${(event) => this._chooseAccent(event.target.value)}">
                    ${own ? '' : html`<span class="cayu-swatch__plus" aria-hidden="true">+</span>`}
                </span>
                <span class="cayu-swatch__name">${get('colors.custom')}</span>
            </div>`;
    }

    view() {
        const { loading, design, colors, themes, previewPage, saving, message, error } = this.state;
        if (loading) {
            return spinner();
        }
        return html`
            <div class="cayu-design">
                <form class="cayu-design__form" @submit="${(event) => this._save(event)}">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('design.title')}</h1>
                        <p class="pf-page__subtitle">${get('design.subtitle')}</p>
                    </div>
                    <cayu-notice .message="${message}"></cayu-notice>
                    ${errorBanner(error)}

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.theme')}</legend>
                        <div class="cayu-choices cayu-choices--theme">
                            ${this._radios('theme', themes, design.theme, (theme) => html`
                                <span class="cayu-theme-sketch cayu-theme-sketch--${theme}" aria-hidden="true">
                                    <span class="cayu-theme-sketch__bar"></span><span class="cayu-theme-sketch__card"></span>
                                </span>
                                <span class="cayu-choice__label">${get(`design.themes.${theme}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.themes.${theme}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.color')}</legend>
                        <p class="pf-hint">${get('design.colorHint')}</p>
                        <div class="cayu-swatches">
                            ${colors.map(color => html`
                                <label class="cayu-swatch ${color === design.color ? 'cayu-swatch--selected' : ''}" title="${get(`colors.${color}`)}">
                                    <input class="pf-visually-hidden" type="radio" name="color" .value="${color}" .checked="${color === design.color}"
                                        @change="${() => this._change('color', color)}">
                                    <span class="cayu-swatch__dot cayu-swatch--${color}-${design.scheme ?? SCHEMES[0]}" aria-hidden="true"></span>
                                    <span class="cayu-swatch__name">${get(`colors.${color}`)}</span>
                                </label>`)}
                            ${this._customSwatch()}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.scheme')}</legend>
                        <p class="pf-hint">${get('design.schemeHint')}</p>
                        <div class="cayu-choices">
                            ${this._radios('scheme', SCHEMES, design.scheme ?? SCHEMES[0], (scheme) => html`
                                <span class="cayu-scheme-sketch cayu-scheme--${design.color}-${scheme}" aria-hidden="true"
                                    data-scheme="${design.color === 'custom' || design.accentColor ? scheme : ''}">
                                    <span></span><span></span><span></span>
                                </span>
                                <span class="cayu-choice__label">${get(`design.schemes.${scheme}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.schemes.${scheme}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.accent')}</legend>
                        <p class="pf-hint">${get('design.accentHint')}</p>
                        <div class="cayu-swatches">
                            <label class="cayu-swatch ${design.accentColor ? '' : 'cayu-swatch--selected'}">
                                <input class="pf-visually-hidden" type="radio" name="accent" value="" .checked="${!design.accentColor}"
                                    @change="${() => this._chooseAccent(null)}">
                                <span class="cayu-swatch__dot cayu-swatch__dot--auto" aria-hidden="true"></span>
                                <span class="cayu-swatch__name">${get('design.accentAuto')}</span>
                            </label>
                            ${SITE_COLORS.map(({ key, seed }) => html`
                                <label class="cayu-swatch ${design.accentColor === seed ? 'cayu-swatch--selected' : ''}" title="${get(`colors.${key}`)}">
                                    <input class="pf-visually-hidden" type="radio" name="accent" .value="${seed}" .checked="${design.accentColor === seed}"
                                        @change="${() => this._chooseAccent(seed)}">
                                    <span class="cayu-swatch__dot cayu-swatch--${key}-brand" aria-hidden="true"></span>
                                    <span class="cayu-swatch__name">${get(`colors.${key}`)}</span>
                                </label>`)}
                            ${this._customAccentSwatch()}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.background')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('background', BACKGROUNDS, design.background ?? BACKGROUNDS[0], (background) => html`
                                <span class="cayu-choice__label">${get(`design.backgrounds.${background}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.backgrounds.${background}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.navigation')}</legend>
                        <div class="cayu-choices cayu-choices--nav">
                            ${this._radios('nav', NAVS, design.nav, (nav) => html`
                                <span class="cayu-nav-sketch cayu-nav-sketch--${nav}" aria-hidden="true">
                                    <span class="cayu-nav-sketch__bar"></span><span class="cayu-nav-sketch__body"></span>
                                </span>
                                <span class="cayu-choice__label">${get(`design.nav.${nav}`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.navHint.${nav}`)}</span>`)}
                        </div>
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" .checked="${design.stickyHeader}"
                                aria-describedby="cayu-design-sticky-hint" @change="${(event) => this._change('stickyHeader', event.target.checked)}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('design.stickyHeader')}</span>
                        </label>
                        <span class="pf-hint" id="cayu-design-sticky-hint">${get('design.stickyHeaderHint')}</span>
                    </fieldset>

                    <fieldset class="cayu-design__group" aria-describedby="cayu-design-width-hint">
                        <legend class="pf-section__title">${get('design.width')}</legend>
                        <span class="pf-hint" id="cayu-design-width-hint">${get('design.widthHint')}</span>
                        <div class="cayu-choices">
                            ${this._radios('width', WIDTHS, design.width ?? WIDTHS[0], (width) => html`
                                <span class="cayu-width-sketch cayu-width-sketch--${width}" aria-hidden="true"><span></span></span>
                                <span class="cayu-choice__label">${get(`design.widths.${width}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.widths.${width}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.footer')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('footer', FOOTERS, design.footer ?? FOOTERS[0], (footer) => html`
                                <span class="cayu-footer-sketch cayu-footer-sketch--${footer}" aria-hidden="true">
                                    <span></span><span></span><span></span>
                                </span>
                                <span class="cayu-choice__label">${get(`design.footers.${footer}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.footers.${footer}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.corners')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('corners', CORNERS, design.corners, (corners) => html`
                                <span class="cayu-corner-sketch cayu-corner-sketch--${corners}" aria-hidden="true"></span>
                                <span class="cayu-choice__label">${get(`design.cornerOptions.${corners}`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.portraits')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('portraits', PORTRAITS, design.portraits ?? PORTRAITS[0], (portraits) => html`
                                <span class="cayu-portrait-sketch cayu-portrait-sketch--${portraits}" aria-hidden="true"></span>
                                <span class="cayu-choice__label">${get(`design.portraitOptions.${portraits}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.portraitOptions.${portraits}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.font')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('font', FONTS, design.font, (font) => html`
                                <span class="cayu-font-sketch cayu-font-sketch--${font}" aria-hidden="true">Aa</span>
                                <span class="cayu-choice__label">${get(`design.fontOptions.${font}`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.fontHints.${font}`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.logo')}</legend>
                        ${design.logoId ? html`<img class="cayu-panel__thumb" src="/api/admin/media/${design.logoId}/file?w=480" alt="">` : ''}
                        <div class="cayu-panel__actions">
                            <button type="button" class="pf-btn pf-btn--outlined" @click="${() => this._chooseLogo()}">
                                ${get(design.logoId ? 'design.changeLogo' : 'design.chooseLogo')}</button>
                            ${design.logoId ? html`<button type="button" class="pf-btn pf-btn--text"
                                @click="${() => this._change('logoId', null)}">${get('design.removeLogo')}</button>` : ''}
                        </div>
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" .checked="${design.showName || !design.logoId}"
                                ?disabled="${!design.logoId}" @change="${(event) => this._change('showName', event.target.checked)}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('design.showName')}</span>
                        </label>
                    </fieldset>

                    <div class="pf-page__footer-actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('design.apply')}</button>
                    </div>
                </form>
                <section class="cayu-design__preview" aria-label="${get('design.preview')}">
                    ${previewPage
                        ? html`<iframe class="cayu-design__frame" title="${get('design.previewTitle')}"></iframe>`
                        : html`<div class="pf-empty">${get('design.noPreview')}</div>`}
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-design-page', DesignPage);
