import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { pickMedia } from '../../media/boundary/MediaPicker.js';
import { LOGO_KIND } from '../../media/entity/MediaFiles.js';
import DESIGN_CHOICES from '../../../../../design-system/design-choices.json' with { type: 'json' };
import { markColor } from '../../../../../design-system/js/sitePalette.js';
import { pageOfLink } from '../entity/PreviewLinks.js';
import { openDesign, saveDesignDraft } from '../control/DesignRequests.js';
import { loadCustomCss } from '../control/CustomCssRequests.js';
import { designChanged, isDirty, previewFailed, previewMoved, previewRetried } from '../entity/DesignSlice.js';
import { WebsitePreview, previewSection } from './WebsitePreview.js';
import { accentColors, colorMoods, mainColors } from './ColorChoices.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { keepInPreview } from '../../../shared/utils/previewFrame.js';
import { UnsavedGuard } from '../../../shared/components/UnsavedGuard.js';
import { loadDesignPreview } from '../../pages/control/PageControl.js';

// the choices of the design, shared with core (checked there by DesignChoicesTest); the first is the default
const NAVS = DESIGN_CHOICES.nav.values;
const SCHEMES = DESIGN_CHOICES.scheme.values;
const BACKGROUNDS = DESIGN_CHOICES.background.values;
const HEADER_TONES = DESIGN_CHOICES.headerTone.values;
const CORNERS = DESIGN_CHOICES.corners.values;
const PORTRAITS = DESIGN_CHOICES.portraits.values;
const WIDTHS = DESIGN_CHOICES.width.values;
const FONTS = DESIGN_CHOICES.font.values;
/** Width of the logo's thumbnail asked for: up to 160 px high (style.css), wide logos sharp also on screens with dense pixels. */
const LOGO_WIDTH = 480;

/**
 * Look of the website: theme, colour palette (all checked for contrast), navigation, corners, photos of people, font, logo — with a preview
 * of the home page. Native radio buttons, so arrow keys and screen readers work without extra code. The draft lives in the store
 * (entity/DesignSlice.js); the preview shows it at once, the website only changes with „Übernehmen“.
 */
class DesignPage extends BaseElement {
    constructor() {
        super();
        this._preview = new WebsitePreview({ loaded: (doc) => this._stayInPreview(doc), failed: (error) => store.dispatch(previewFailed(error)),
            load: (pageId, view) => loadDesignPreview(pageId, view, this.state.design) });
        this._guard = new UnsavedGuard(() => isDirty(store.getState().design));
    }

    extractState(state) {
        return { ...state.design, design: state.design.draft, dirty: isDirty(state.design), site: state.site.site, pages: state.pages.list, home: state.site.homePageId,
            customCss: state.customCss.saved };
    }

    connectedCallback() {
        super.connectedCallback();
        this._guard.start();
        store.dispatch(openDesign());
        store.dispatch(loadCustomCss());
    }

    disconnectedCallback() {
        this._guard.stop();
        super.disconnectedCallback();
    }

    onBeforeLeave(_location, commands) {
        return this._guard.beforeLeave(commands);
    }

    /** The preview again when it shows another page or view, a choice was made or the design was saved. */
    _refreshPreview() {
        const { preview, design, savedAt } = this.state;
        this._preview.show(this.querySelector('.cayu-design__frame'), preview, [savedAt, design]);
    }

    _retryPreview() {
        this._preview.forget();
        store.dispatch(previewRetried());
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
            store.dispatch(previewMoved({ pageId: found.page.id, view: found.view }));
        }
    }

    _change(key, value) {
        store.dispatch(designChanged({ key, value }));
    }

    /**
     * The own colour's dot and the sketches of the colour mood show its palettes — computed colours, so set as
     * variables.
     */
    afterViewUpdate() {
        this._refreshPreview();
        const { design } = this.state;
        const shown = this.querySelector('.cayu-swatch__shown');
        const variant = design?.scheme ?? SCHEMES[0];
        const current = design?.customPalettes?.[variant];
        if (shown && current) {
            shown.style.setProperty('--cayu-swatch-color', markColor(variant, current));
        }
        this.querySelectorAll('.cayu-scheme-sketch[data-scheme]').forEach((sketch) => {
            // no computed palette (a preset colour with the automatic accent): the colours of its class again, not those set before
            const colors = design?.customPalettes?.[sketch.dataset.scheme];
            const shades = colors ? [markColor(sketch.dataset.scheme, colors), colors.secondaryContainer, colors.tertiaryContainer] : ['', '', ''];
            shades.forEach((shade, index) => sketch.style.setProperty(`--cayu-scheme-${index + 1}`, shade));
        });
    }

    async _chooseLogo() {
        // the logo may also be a drawing (SVG, MEDIA_KINDS.logo)
        const id = await pickMedia({ language: this.state.site.defaultLanguage, kind: LOGO_KIND });
        if (id) {
            this._change('logoId', id);
        }
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(saveDesignDraft());
    }

    _radios(name, values, current, render) {
        return values.map(value => html`
            <label class="cayu-choice ${value === current ? 'cayu-choice--selected' : ''}">
                <input class="pf-visually-hidden" type="radio" name="${name}" .value="${value}" .checked="${value === current}"
                    @change="${() => this._change(name, value)}">
                ${render(value)}
            </label>`);
    }

    view() {
        const { loading, design, colors, themes, preview, previewError, saving, message, error, customCss, dirty } = this.state;
        if (loading) {
            return spinner();
        }
        if (!design) {
            return errorBanner(infoText(error));
        }
        const radios = (name, values, current, render) => this._radios(name, values, current, render);
        return html`
            <div class="cayu-design">
                <form class="cayu-design__form" @submit="${(event) => this._save(event)}">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('design.title')}</h1>
                        <p class="pf-page__subtitle">${get('design.subtitle')}</p>
                    </div>
                    <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                    ${errorBanner(infoText(error))}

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

                    ${mainColors(design, colors)}
                    ${colorMoods(design, radios)}
                    ${accentColors(design)}

                    <fieldset class="cayu-design__group">
                        <legend class="pf-section__title">${get('design.background')}</legend>
                        <div class="cayu-choices">
                            ${this._radios('background', BACKGROUNDS, design.background ?? BACKGROUNDS[0], (background) => html`
                                <span class="cayu-choice__label">${get(`design.backgrounds.${background}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.backgrounds.${background}.description`)}</span>`)}
                        </div>
                    </fieldset>

                    <fieldset class="cayu-design__group" aria-describedby="cayu-design-header-tone-hint">
                        <legend class="pf-section__title">${get('design.headerTone')}</legend>
                        <span class="pf-hint" id="cayu-design-header-tone-hint">${get('design.headerToneHint')}</span>
                        <div class="cayu-choices">
                            ${this._radios('headerTone', HEADER_TONES, design.headerTone ?? HEADER_TONES[0], (tone) => html`
                                <span class="cayu-choice__label">${get(`design.headerTones.${tone}.name`)}</span>
                                <span class="pf-hint pf-hint--small">${get(`design.headerTones.${tone}.description`)}</span>`)}
                        </div>
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" .checked="${design.headerOnPhoto}"
                                aria-describedby="cayu-design-header-photo-hint" @change="${(event) => this._change('headerOnPhoto', event.target.checked)}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('design.headerOnPhoto')}</span>
                        </label>
                        <span class="pf-hint" id="cayu-design-header-photo-hint">${get('design.headerOnPhotoHint')}</span>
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
                        <label class="pf-checkbox">
                            <input class="pf-checkbox__input" type="checkbox" .checked="${design.contactBar}"
                                aria-describedby="cayu-design-contact-bar-hint" @change="${(event) => this._change('contactBar', event.target.checked)}">
                            <span class="pf-checkbox__box" aria-hidden="true"></span>
                            <span class="pf-checkbox__label">${get('design.contactBar')}</span>
                        </label>
                        <span class="pf-hint" id="cayu-design-contact-bar-hint">${get('design.contactBarHint')}</span>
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
                        ${design.logoId ? html`<img class="cayu-panel__thumb" src="/api/admin/media/${design.logoId}/file?w=${LOGO_WIDTH}" alt="">` : ''}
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

                    <fieldset class="cayu-design__group" aria-describedby="cayu-design-css-hint">
                        <legend class="pf-section__title">${get('design.css.title')}</legend>
                        <span class="pf-hint" id="cayu-design-css-hint">${get(customCss?.active ? 'design.css.stateOn' : 'design.css.stateOff')}</span>
                        <div class="cayu-panel__actions">
                            <a class="pf-btn pf-btn--outlined" href="/admin/design/css">${get('design.css.edit')}</a>
                        </div>
                    </fieldset>

                    <div class="pf-page__footer-actions">
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving}">${get('design.apply')}</button>
                    </div>
                </form>
                ${previewSection(preview, previewError, () => this._retryPreview(), dirty ? get('design.notApplied') : '')}
            </div>
        `;
    }
}

customElements.define('cayu-design-page', DesignPage);
