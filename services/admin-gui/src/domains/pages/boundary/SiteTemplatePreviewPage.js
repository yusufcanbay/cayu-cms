import { html, nothing } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { Router } from '../../../libs/vaadin-router.js';
import { icon } from '../../../shared/icons.js';
import store from '../../../store/Store.js';
import { siteTemplateName, siteTemplateText } from '../control/PageControl.js';
import { openTemplatePreview, showTemplatePage } from '../control/SiteTemplateRequests.js';
import { previewPath } from '../entity/SiteTemplates.js';
import { PREVIEW_WIDTHS, widthChosen } from '../entity/TemplatePreviewSlice.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { keepInPreview } from '../../../shared/utils/previewFrame.js';

/**
 * A website template as a whole website, before it is chosen — to click through its pages (also to show it to a
 * customer), on a computer or as on a phone. Nothing is saved; on an empty website it can be taken from here.
 * Admins only. The template, its pages and the page shown are in the store (templatePreview).
 */
class SiteTemplatePreviewPage extends BaseElement {
    extractState(state) {
        return state.templatePreview;
    }

    onBeforeEnter(location) {
        this.templateKey = location.params.key;
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(openTemplatePreview(this.templateKey));
    }

    _show(path) {
        store.dispatch(showTemplatePage({ key: this.templateKey, path }));
    }

    /**
     * The frame shows the template, not the website: a link to one of its pages opens that page here, every other
     * link and every form stay where they are.
     */
    _wire(frame) {
        frame.addEventListener('load', () => keepInPreview(frame.contentDocument, (href) => this._openInPreview(href)));
    }

    _openInPreview(href) {
        const path = previewPath(href, this.state.pages);
        if (path) {
            this._show(path);
        }
    }

    afterViewUpdate() {
        const frame = this.querySelector('.cayu-template-preview__frame');
        if (frame && !frame.dataset.wired) {
            frame.dataset.wired = 'true';
            this._wire(frame);
        }
        // the page asked for last, once it is there (also again after the frame was drawn anew)
        if (frame && this.state.shown && frame.dataset.shown !== this.state.shown) {
            frame.dataset.shown = this.state.shown;
            frame.srcdoc = this.state.html;
        }
    }

    view() {
        const { loading, template, pages, path, width, available, error } = this.state;
        const name = template ? siteTemplateName(template, get) : '';
        return html`
            <div class="pf-page cayu-template-preview">
                <a class="cayu-template-preview__back" href="/admin/site-templates">${icon('arrow-left', 18)} ${get('siteTemplates.preview.back')}</a>
                ${errorBanner(infoText(error))}
                ${loading ? spinner() : ''}
                ${template ? html`
                    ${pageHeader(name, siteTemplateText(template, get), available ? html`
                        <button type="button" class="pf-btn pf-btn--filled"
                            @click="${() => Router.go({ pathname: '/admin/pages', search: `?template=${encodeURIComponent(template.key)}` })}">${get('siteTemplates.choose')}</button>` : nothing)}
                    <div class="cayu-template-preview__bar">
                        <cayu-select control-id="cayu-tp-page" class="cayu-template-preview__page" .label="${get('siteTemplates.preview.page')}" .value="${path}"
                            .options="${pages.map(page => ({ value: page.path, label: page.title }))}"
                            @field-change="${(event) => this._show(event.detail.value)}"></cayu-select>
                        <cayu-chip-group .label="${get('siteTemplates.preview.width')}" .value="${width}"
                            .options="${PREVIEW_WIDTHS.map(option => ({ value: option, label: get(`siteTemplates.preview.widths.${option}`),
                                icon: icon(option === 'phone' ? 'device-mobile' : 'device-tv', 18) }))}"
                            @field-change="${(event) => store.dispatch(widthChosen(event.detail.value))}"></cayu-chip-group>
                    </div>
                    <p class="cayu-template-preview__hint">${get('siteTemplates.preview.hint')}</p>` : ''}
                <div class="cayu-template-preview__stage ${width === 'phone' ? 'cayu-template-preview__stage--phone' : ''}" ?hidden="${!template}">
                    <iframe class="cayu-template-preview__frame" title="${get('siteTemplates.preview.frame', { name })}"></iframe>
                </div>
            </div>
        `;
    }
}

customElements.define('cayu-site-template-preview-page', SiteTemplatePreviewPage);
