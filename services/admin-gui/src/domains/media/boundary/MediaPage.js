import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import { siteViews } from '../../../shared/utils/views.js';
import { loadSite } from '../../pages/control/PageControl.js';
import { loadMedia } from '../control/MediaControl.js';
import { mediaGrid } from './MediaGrid.js';
import { mediaDetailDialog } from './MediaDetailDialog.js';
import { dropZone, fileDrop } from './UploadButton.js';

/**
 * Media library: upload (button or drag & drop), grid with "alt text missing", details per medium.
 */
class MediaPage extends BaseElement {
    constructor() {
        super();
        this.state = { loading: true, media: [], site: null, busy: false, message: null, errors: [] };
    }

    connectedCallback() {
        super.connectedCallback();
        this._load();
    }

    _set(changes) {
        Object.assign(this.state, changes);
        this.triggerViewUpdate();
    }

    async _load() {
        const [media, site] = await Promise.all([loadMedia(), loadSite()]);
        this._set({ loading: false, media, site });
    }

    /** Files dragged anywhere onto the page are uploaded; the drop zone lights up meanwhile. */
    _drop() {
        this._fileDrop = this._fileDrop ?? fileDrop((dragging) => this._set({ dragging }), () => this._uploadHandlers());
        return this._fileDrop;
    }

    _uploadHandlers() {
        return {
            onStart: () => this._set({ busy: true, message: null, errors: [] }),
            onDone: async (uploaded, errors) => {
                this._set({ busy: false, errors, message: uploaded.length ? get('media.uploaded', { count: uploaded.length }) : null });
                await this._load();
            },
        };
    }

    async _open(media) {
        const result = await mediaDetailDialog(media, siteViews(this.state.site));
        if (result) {
            this._set({ message: get(result === 'deleted' ? 'media.deleted' : 'media.saved', { name: media.fileName }) });
            await this._load();
        }
    }

    view() {
        const { loading, media, site, busy, message, errors, dragging } = this.state;
        const drop = this._drop();
        return html`
            <div class="pf-page" @dragenter="${drop.enter}" @dragover="${drop.over}" @dragleave="${drop.leave}" @drop="${drop.drop}">
                <div class="pf-page__header">
                    <div class="pf-page__heading">
                        <h1 class="pf-page__title">${get('media.title')}</h1>
                        <p class="pf-page__subtitle">${get('media.subtitle')}</p>
                    </div>
                </div>
                ${dropZone({ id: 'cayu-media-upload', active: dragging, hint: get('media.drop.hint'), ...this._uploadHandlers() })}
                <div aria-live="polite">
                    ${busy ? html`<div class="pf-banner pf-banner--info">${get('media.uploading')}</div>` : ''}
                    ${message ? html`<div class="pf-banner pf-banner--success">${message}</div>` : ''}
                </div>
                ${errors.length ? html`<div class="pf-banner pf-banner--error" role="alert">${errors.map(e => html`<div>${e}</div>`)}</div>` : ''}
                ${loading ? html`<div class="pf-loading"><div class="pf-spinner" role="status" aria-label="${get('common.loading')}"></div></div>`
                    : media.length === 0 ? html`<div class="pf-empty">${get('media.empty')}</div>`
                    : mediaGrid(media, { language: site?.defaultLanguage ?? 'de', onPick: (m) => this._open(m) })}
            </div>
        `;
    }
}

customElements.define('cayu-media-page', MediaPage);
