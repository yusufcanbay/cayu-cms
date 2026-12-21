import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import '../../../shared/components/Field/CayuCheckbox.js';
import '../../../shared/components/Field/CayuCodeInput.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { keepInPreview } from '../../../shared/utils/previewFrame.js';
import { loadWebsitePreview } from '../../pages/control/PageControl.js';
import { openCustomCss, saveCustomCss } from '../control/CustomCssRequests.js';
import { cssDiscarded, cssPreviewed, cssPreviewMoved, cssSwitchToggled, cssTyped, errorLine, isDirty } from '../entity/CustomCssSlice.js';
import { pageOfLink } from '../entity/PreviewLinks.js';

/** Rows of the field: the column is as high as the window, the field fills it (style.css), this is only the start. */
const ROWS = 24;
/** The guide with the stable class names, in the language of the admin (German, else English). */
const GUIDE = {
    de: 'https://codeberg.org/cayu-cms/cayu-cms/src/branch/main/project_md/eigenes-css.md',
    en: 'https://codeberg.org/cayu-cms/cayu-cms/src/branch/main/docs/en/eigenes-css.md',
};

/**
 * Own CSS for experts (ticket #20), admins only: a page of its own beside the design, so the field has room. The preview beside it shows the
 * website with what is typed — taken with „Vorschau aktualisieren“, set into the page as a stylesheet of its own (the stored custom.css of the
 * preview is switched off there), so nothing is saved for it. Leaving with changes not saved asks first.
 */
class CustomCssPage extends BaseElement {
    extractState(state) {
        return { ...state.customCss, dirty: isDirty(state.customCss), site: state.site.site, pages: state.pages.list, home: state.site.homePageId };
    }

    connectedCallback() {
        super.connectedCallback();
        this._onBeforeUnload = (event) => {
            if (isDirty(store.getState().customCss)) {
                event.preventDefault();
            }
        };
        window.addEventListener('beforeunload', this._onBeforeUnload);
        store.dispatch(openCustomCss());
    }

    disconnectedCallback() {
        window.removeEventListener('beforeunload', this._onBeforeUnload);
        super.disconnectedCallback();
    }

    /** Vaadin Router: another page of the admin with changes not saved — only after a yes. */
    async onBeforeLeave(_location, commands) {
        if (!isDirty(store.getState().customCss)) {
            return undefined;
        }
        const leave = await confirmDialog({ title: get('design.css.leaveTitle'), text: get('design.css.leaveText'), confirmLabel: get('design.css.leave') });
        return leave ? undefined : commands.prevent();
    }

    afterViewUpdate() {
        this._refreshPreview();
        this._showCss();
        this._goToError();
    }

    async _refreshPreview() {
        const { preview } = this.state;
        const frame = this.querySelector('.cayu-design__frame');
        const key = `${preview.pageId}|${preview.view}|${this.state.saved?.css}|${this.state.saved?.active}`;
        if (!frame || !preview.pageId || key === this._previewKey) {
            return;
        }
        this._previewKey = key;
        if (!frame.dataset.wired) {
            frame.dataset.wired = 'true';
            frame.addEventListener('load', () => this._previewLoaded(frame.contentDocument));
        }
        frame.srcdoc = await loadWebsitePreview(preview.pageId, preview.view);
    }

    _previewLoaded(doc) {
        keepInPreview(doc, (href) => this._openInPreview(href));
        // the stored custom.css is not what is typed: switched off, the typed one comes as a stylesheet of its own
        doc.querySelectorAll('link[href*="/custom.css"]').forEach((link) => { link.disabled = true; });
        this._sheet = new doc.defaultView.CSSStyleSheet();
        doc.adoptedStyleSheets = [...doc.adoptedStyleSheets, this._sheet];
        this._shownCss = null;
        this._showCss();
    }

    /** What the preview shows: the CSS taken last, while the switch is on. */
    _showCss() {
        const { shown, draft } = this.state;
        const css = draft?.active ? shown : '';
        if (!this._sheet || css === this._shownCss) {
            return;
        }
        this._shownCss = css;
        // CSS the browser does not understand is left out by it, as on the website — the server checks the rest when saving
        this._sheet.replaceSync(css);
    }

    _openInPreview(href) {
        const { site, pages, home } = this.state;
        const found = pageOfLink(href, pages, home, site);
        if (found) {
            store.dispatch(cssPreviewMoved({ pageId: found.page.id, view: found.view }));
        }
    }

    /** A rule broken: the cursor to its line, once per error. */
    _goToError() {
        const line = errorLine(this.state.error);
        if (!line || this._errorShown === this.state.error) {
            return;
        }
        this._errorShown = this.state.error;
        this.querySelector('cayu-code-input')?.goToLine(line);
    }

    _save(event) {
        event.preventDefault();
        store.dispatch(cssPreviewed());
        store.dispatch(saveCustomCss());
    }

    view() {
        const { loading, draft, preview, saving, message, error, dirty } = this.state;
        if (loading) {
            return spinner();
        }
        if (!draft) {
            return errorBanner(infoText(error));
        }
        const fieldError = errorLine(error) ? infoText(error) : null;
        return html`
            <div class="cayu-design cayu-design--wide">
                <form class="cayu-design__form" @submit="${(event) => this._save(event)}">
                    <a class="pf-btn pf-btn--text cayu-design__back" href="/admin/design">${get('design.css.back')}</a>
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('design.css.title')}</h1>
                        <p class="pf-page__subtitle">${get('design.css.subtitle')}</p>
                    </div>
                    <div class="pf-banner pf-banner--warning" role="note">
                        <p>${get('design.css.warning')}</p>
                        <p><a href="${GUIDE[document.documentElement.lang] ?? GUIDE.en}" target="_blank" rel="noopener">${get('design.css.guide')}</a></p>
                    </div>
                    <cayu-notice .message="${message ? get(message) : null}"></cayu-notice>
                    ${fieldError ? '' : errorBanner(infoText(error))}
                    <cayu-checkbox .label="${get('design.css.active')}" .hint="${get('design.css.activeHint')}" .checked="${draft.active}"
                        @field-change="${(event) => store.dispatch(cssSwitchToggled(event.detail.value))}"></cayu-checkbox>
                    <cayu-code-input class="cayu-design__code" .label="${get('design.css.field')}" .hint="${get('design.css.fieldHint')}"
                        .value="${draft.css}" .error="${fieldError}" rows="${ROWS}"
                        @field-change="${(event) => store.dispatch(cssTyped(event.detail.value))}"></cayu-code-input>
                    <div class="pf-page__footer-actions">
                        <button type="button" class="pf-btn pf-btn--outlined" @click="${() => store.dispatch(cssPreviewed())}">${get('design.css.preview')}</button>
                        <button type="button" class="pf-btn pf-btn--text" ?disabled="${!dirty}" @click="${() => store.dispatch(cssDiscarded())}">
                            ${get('design.css.discard')}</button>
                        <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${saving || !dirty}">${get('design.css.save')}</button>
                    </div>
                </form>
                <section class="cayu-design__preview" aria-label="${get('design.preview')}">
                    ${preview.pageId
                        ? html`<iframe class="cayu-design__frame" title="${get('design.previewTitle')}"></iframe>`
                        : html`<div class="pf-empty">${get('design.noPreview')}</div>`}
                </section>
            </div>
        `;
    }
}

customElements.define('cayu-custom-css-page', CustomCssPage);
