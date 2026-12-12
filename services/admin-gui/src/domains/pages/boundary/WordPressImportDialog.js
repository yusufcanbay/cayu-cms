import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { runWordPressImport, takeOldColor } from '../control/SiteTemplateRequests.js';
import { importFileChosen, wordPressImportOpened } from '../entity/WordPressImportSlice.js';
import { importWarningText } from '../entity/ImportWarnings.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { holdEscape } from '../../../shared/components/Dialog.js';

/**
 * "Aus WordPress importieren": the export file (WordPress → Tools → Export) is uploaded, the server takes pages,
 * posts and images over as drafts; then a report with what was left out. Fires 'cancel' (nothing imported) or
 * 'imported' (detail = report) when closed. The import is in the store (wordPressImport); only the file chosen (a file
 * is no data for the store) stays here.
 */
class WordPressImportDialog extends BaseElement {
    extractState(state) {
        return state.wordPressImport;
    }

    connectedCallback() {
        store.dispatch(wordPressImportOpened());
        // a dialog opened on top of it takes Escape itself; while the import runs it stays
        this._release = holdEscape(this, () => {
            if (!this.state.running) {
                this._close();
            }
        });
        super.connectedCallback();
        this.querySelector('#cayu-import-file')?.focus();
    }

    disconnectedCallback() {
        this._release();
        super.disconnectedCallback();
    }

    _close() {
        const { report } = this.state;
        this.dispatchEvent(report
            ? new CustomEvent('imported', { bubbles: true, detail: report })
            : new CustomEvent('cancel', { bubbles: true }));
    }

    async _submit(event) {
        event.preventDefault();
        if (!this._file) {
            return;
        }
        const imported = await store.dispatch(runWordPressImport(this._file));
        if (!imported.error) {
            // the report is drawn on the next microtask: draw it now, so its heading can take the focus
            this.triggerViewUpdate();
            this.querySelector('#cayu-import-heading')?.focus();
        }
    }

    _chooseFile(file) {
        this._file = file;
        store.dispatch(importFileChosen());
        this.triggerViewUpdate();
    }

    /** The colour found in the export, to take over — or a word where to choose one. A template does not change the website: only named then. */
    _color(report) {
        const { colorTaken, takingColor } = this.state;
        if (!report.color) {
            return html`<p class="pf-hint">${get('import.noColor')}</p>`;
        }
        if (report.template) {
            return html`
                <div class="cayu-import__color">
                    <span class="cayu-import__swatch" aria-hidden="true"></span>
                    <span>${get('import.colorInfo', { color: report.color })}</span>
                </div>`;
        }
        return html`
            <div class="cayu-import__color">
                <span class="cayu-import__swatch" aria-hidden="true"></span>
                <span>${get('import.color', { color: report.color })}</span>
                ${colorTaken
                    ? html`<span class="pf-badge pf-badge--success" role="status">${get('import.colorTaken')}</span>`
                    : html`<button type="button" class="pf-btn pf-btn--outlined" ?disabled="${takingColor}"
                        @click="${() => store.dispatch(takeOldColor(report.color))}">${get('import.takeColor')}</button>`}
            </div>`;
    }

    afterViewUpdate() {
        const swatch = this.querySelector('.cayu-import__swatch');
        if (swatch && this.state.report?.color) {
            swatch.style.setProperty('--cayu-import-color', this.state.report.color);
        }
    }

    _report(report) {
        return html`
            <p>${get('import.done', { pages: report.pages, posts: report.posts, media: report.media })}</p>
            ${report.skipped ? html`<p class="pf-hint">${get('import.skipped', { count: report.skipped })}</p>` : ''}
            ${report.warnings.length ? html`
                <h3 class="cayu-import__subtitle" id="cayu-import-warnings">${get('import.warnings', { count: report.warnings.length })}</h3>
                <!-- scrolls when long: focusable, so it can be scrolled with the keyboard -->
                <ul class="cayu-import__warnings" tabindex="0" aria-labelledby="cayu-import-warnings">
                    ${report.warnings.map(warning => html`<li>${importWarningText(warning, get)}</li>`)}
                </ul>` : ''}
            ${report.template ? html`
                <p>${get('import.template')}</p>
                <p><a class="pf-btn pf-btn--filled" href="/admin/site-templates/${report.template}">${get('import.viewTemplate')}</a></p>` : html`
                ${report.menus > 0 ? html`<p class="pf-hint">${get('import.menus', { count: report.menus })}</p>` : ''}
                <p class="pf-hint">${get('import.next')}</p>`}
            ${this._color(report)}`;
    }

    view() {
        const { running, report, error } = this.state;
        const file = this._file;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-import-heading"
                    @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-import-heading" tabindex="-1">${get(report ? 'import.doneTitle' : 'import.title')}</h2>
                    ${errorBanner(infoText(error))}
                    <div class="pf-dialog__body">
                        ${report ? this._report(report) : html`
                            <p>${get('import.intro')}</p>
                            <cayu-file-field control-id="cayu-import-file" accept=".xml,text/xml,application/xml" required .disabled="${running}"
                                .label="${get('import.file')}" .hint="${get('import.fileHint')}"
                                @field-change="${(event) => this._chooseFile(event.detail.value)}"></cayu-file-field>
                            ${running ? html`
                                <div class="cayu-import__running" role="status">
                                    <div class="pf-spinner" aria-hidden="true"></div>
                                    <span>${get('import.running')}</span>
                                </div>` : ''}`}
                    </div>
                    <div class="pf-dialog__actions">
                        ${report ? html`
                            <button type="button" class="pf-btn pf-btn--filled" @click="${() => this._close()}">${get('import.close')}</button>` : html`
                            <button type="button" class="pf-btn pf-btn--text" ?disabled="${running}" @click="${() => this._close()}">${get('common.cancel')}</button>
                            <button type="submit" class="pf-btn pf-btn--filled" ?disabled="${running || !file}">${get('import.start')}</button>`}
                    </div>
                </form>
            </div>
        `;
    }
}

customElements.define('cayu-wordpress-import-dialog', WordPressImportDialog);
