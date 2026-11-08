import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { importWordPress } from '../control/PageControl.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { isDialogOpen } from '../../../shared/components/Dialog.js';

/**
 * "Aus WordPress importieren": the export file (WordPress → Tools → Export) is uploaded, the server takes pages,
 * posts and images over as drafts; then a report with what was left out. Fires 'cancel' (nothing imported) or
 * 'imported' (detail = report) when closed.
 */
class WordPressImportDialog extends BaseElement {
    constructor() {
        super();
        this.state = { file: null, running: false, report: null, error: null };
    }

    connectedCallback() {
        this._opener = document.activeElement;
        this._onKey = (event) => {
            // a dialog opened on top of it takes Escape itself
            if (event.key === 'Escape' && !this.state.running && !isDialogOpen()) {
                this._close();
            }
        };
        document.addEventListener('keydown', this._onKey);
        super.connectedCallback();
        this.querySelector('#cayu-import-file')?.focus();
    }

    disconnectedCallback() {
        document.removeEventListener('keydown', this._onKey);
        this._opener?.focus?.();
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
        if (!this.state.file) {
            return;
        }
        this._set({ running: true, error: null });
        try {
            const report = await importWordPress(this.state.file);
            this._set({ running: false, report });
            this.querySelector('#cayu-import-heading')?.focus();
        } catch (err) {
            this._set({ running: false, error: errorText(err) });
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
                    ${report.warnings.map(warning => html`<li>${warning}</li>`)}
                </ul>` : ''}
            ${report.menus > 0 ? html`<p class="pf-hint">${get('import.menus', { count: report.menus })}</p>` : ''}
            <p class="pf-hint">${get('import.next')}</p>`;
    }

    view() {
        const { file, running, report, error } = this.state;
        return html`
            <div class="pf-dialog-scrim">
                <form class="pf-dialog" role="dialog" aria-modal="true" aria-labelledby="cayu-import-heading"
                    @submit="${(event) => this._submit(event)}">
                    <h2 class="pf-dialog__title" id="cayu-import-heading" tabindex="-1">${get(report ? 'import.doneTitle' : 'import.title')}</h2>
                    ${errorBanner(error)}
                    <div class="pf-dialog__body">
                        ${report ? this._report(report) : html`
                            <p>${get('import.intro')}</p>
                            <div class="pf-field">
                                <label class="pf-field__label" for="cayu-import-file">${get('import.file')}</label>
                                <span class="pf-hint" id="cayu-import-file-hint">${get('import.fileHint')}</span>
                                <input class="pf-input" id="cayu-import-file" type="file" accept=".xml,text/xml,application/xml" required
                                    aria-describedby="cayu-import-file-hint" ?disabled="${running}"
                                    @change="${(event) => this._set({ file: event.target.files[0] ?? null, error: null })}">
                            </div>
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
