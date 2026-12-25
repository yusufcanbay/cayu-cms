import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import store from '../../../store/Store.js';
import { get } from '../../../App.js';
import { icon } from '../../../shared/icons.js';
import { errorBanner } from '../../../shared/components/PageParts.js';
import { confirmDialog } from '../../../shared/components/ConfirmDialog.js';
import { errorText } from '../../../shared/utils/errorText.js';
import { ensureConfirmed } from '../../auth/boundary/ConfirmPasskeyDialog.js';
import { refreshSettings } from '../control/SettingsRequests.js';
import { importExport } from '../control/SettingsControl.js';

/**
 * <cayu-site-import>: an export brought back — from this website or another CaYu. It replaces the website, so it asks first, then for the passkey;
 * the website as it was is kept on the server before (the way back for people without access to it). Says afterwards what came in and which webhooks
 * need setting up again (their secret stays on the server they were made on).
 * Keeps its state itself, not in the store: the chosen file is no plain data (the store holds only such), and nothing else needs it.
 */
class SiteImport extends BaseElement {
    constructor() {
        super();
        this.state = { file: null, importing: false, report: null, error: null };
    }

    async _import(event) {
        event.preventDefault();
        const { file } = this.state;
        if (!await confirmDialog({ title: get('settings.import.confirmTitle'), text: get('settings.import.confirmText'),
            confirmLabel: get('settings.import.confirm'), danger: true })) {
            return;
        }
        if (!await ensureConfirmed()) {
            return;
        }
        this._set({ importing: true, report: null, error: null });
        try {
            const report = await importExport(file);
            event.target.reset();
            this._set({ importing: false, file: null, report });
            // another website now: the settings above are still those before
            store.dispatch(refreshSettings());
        } catch (err) {
            this._set({ importing: false, error: errorText(err) });
        }
    }

    _report() {
        const { report } = this.state;
        if (!report) {
            return '';
        }
        // webhooks and missing media stay on the page: something to do, not just news that goes away
        const webhooks = report.webhooks > 0 ? html`<p class="pf-hint">${get('settings.import.webhooks', { count: report.webhooks })}</p>` : '';
        const missing = report.mediaMissing > 0 ? html`<p class="pf-hint">${get('settings.import.mediaMissing', { count: report.mediaMissing })}</p>` : '';
        return html`
            <cayu-notice .message="${get('settings.import.done', { pages: report.pages, forms: report.forms, media: report.media })}"></cayu-notice>
            ${missing}
            ${webhooks}`;
    }

    view() {
        const { file, importing, error } = this.state;
        return html`
            <section class="pf-card pf-section" aria-labelledby="cayu-settings-import">
                <h2 class="pf-section__title" id="cayu-settings-import">${get('settings.import.title')}</h2>
                <p class="pf-hint" id="cayu-settings-import-hint">${get('settings.import.hint')}</p>
                ${errorBanner(error)}
                ${this._report()}
                <form @submit="${(event) => this._import(event)}">
                    <cayu-file-field control-id="cayu-settings-import-file" accept=".zip,application/zip" required describedby="cayu-settings-import-hint"
                        .label="${get('settings.import.file')}" @field-change="${(event) => this._set({ file: event.detail.value })}"></cayu-file-field>
                    <div class="pf-section__actions">
                        <button type="submit" class="pf-btn pf-btn--outlined" ?disabled="${importing || !file}">
                            ${icon('upload')} ${get(importing ? 'settings.import.running' : 'settings.import.button')}</button>
                    </div>
                </form>
            </section>`;
    }
}

customElements.define('cayu-site-import', SiteImport);
