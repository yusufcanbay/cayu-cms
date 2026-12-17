import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { FOOTER_COLUMNS, FOOTER_LEGAL, FOOTER_TONES } from '../../../shared/contracts.js';
import { pageTitle } from '../../../shared/utils/views.js';
import { saveAndRefresh } from './EditorHost.js';
import { footerColumnsChosen, footerLegalChosen, footerToneChosen } from '../entity/EditorSlice.js';
import store from '../../../store/Store.js';

/*
 * <cayu-editor-footer-panel>: the footer of every page as a whole (ticket #45) — how many columns stand side by side, light or dark, and the pages it always
 * links: the legal notice and the privacy policy. They cannot be left out: publishing the footer is refused while one is not chosen or not online.
 */

class EditorFooterPanel extends BaseElement {
    extractState(state) {
        return { footer: state.editor.footer, pages: state.pages.list, language: state.site.site?.defaultLanguage };
    }

    /** No page yet, or one of the pages by its title in the default language. */
    _pageOptions() {
        const { pages, language } = this.state;
        const none = { value: '', label: get('editor.footer.noPage') };
        return [none, ...pages.map(page => ({ value: page.id, label: pageTitle(page, language) }))];
    }

    view() {
        const { footer } = this.state;
        if (!footer) {
            return '';
        }
        return html`
            <h2 class="cayu-panel__title" tabindex="-1">${get('editor.footer.panelTitle')}</h2>
            <section class="cayu-panel__section" aria-labelledby="cayu-footer-columns-title">
                <h3 class="cayu-panel__subtitle" id="cayu-footer-columns-title">${get('editor.footer.columns')}</h3>
                <cayu-select control-id="cayu-footer-columns" .label="${get('editor.footer.columnsLabel')}" .hint="${get('editor.footer.columnsHint')}"
                    .value="${footer.columns}" .options="${FOOTER_COLUMNS.map(choice => ({ value: choice, label: get(`editor.footer.columnOptions.${choice}`) }))}"
                    @field-change="${(event) => this._columns(event.detail.value)}"></cayu-select>
                <cayu-select control-id="cayu-footer-tone" .label="${get('editor.footer.tone')}" .hint="${get('editor.footer.toneHint')}"
                    .value="${footer.tone}" .options="${FOOTER_TONES.map(tone => ({ value: tone, label: get(`editor.footer.toneOptions.${tone}`) }))}"
                    @field-change="${(event) => this._tone(event.detail.value)}"></cayu-select>
            </section>
            <section class="cayu-panel__section" aria-labelledby="cayu-footer-legal-title">
                <h3 class="cayu-panel__subtitle" id="cayu-footer-legal-title">${get('editor.footer.legal')}</h3>
                <p class="pf-hint">${get('editor.footer.legalHint')}</p>
                ${Object.values(FOOTER_LEGAL).map(kind => html`
                    <cayu-select control-id="cayu-footer-${kind}" .label="${get(`editor.footer.${kind}`)}" .value="${footer.legal[kind] ?? ''}"
                        .options="${this._pageOptions()}" .required="${true}"
                        @field-change="${(event) => this._chosen(kind, event.detail.value)}"></cayu-select>`)}
            </section>`;
    }

    _columns(columns) {
        store.dispatch(footerColumnsChosen({ columns, footer: true }));
        saveAndRefresh();
    }

    _tone(tone) {
        store.dispatch(footerToneChosen({ tone, footer: true }));
        saveAndRefresh();
    }

    _chosen(kind, pageId) {
        store.dispatch(footerLegalChosen({ kind, pageId, footer: true }));
        saveAndRefresh();
    }
}

customElements.define('cayu-editor-footer-panel', EditorFooterPanel);
