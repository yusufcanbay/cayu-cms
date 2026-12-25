import { html } from '../../../libs/lit-html.js';
import BaseElement from '../../../BaseElement.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { siteViews } from '../../../shared/utils/views.js';
import { loadLibrary, uploadToLibrary } from '../control/MediaRequests.js';
import { mediumChanged, selectMedia } from '../entity/MediaSlice.js';
import { mediaGrid } from './MediaGrid.js';
import { mediaDetailDialog } from './MediaDetailDialog.js';
import { mayChange } from '../entity/MediaFiles.js';
import { dropZone, fileDrop, uploadErrorText } from './UploadButton.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { errorBanner, pageHeader, spinner } from '../../../shared/components/PageParts.js';

/**
 * Media library: upload (button or drag & drop), grid with "alt text missing", details per medium. The media live in
 * the store (entity/MediaSlice.js); whether files are dragged over the page right now only here (it is only the view).
 */
class MediaPage extends BaseElement {
    extractState(state) {
        return { ...state.media, media: selectMedia(state.media), site: state.site.site };
    }

    connectedCallback() {
        super.connectedCallback();
        store.dispatch(loadLibrary());
    }

    _upload(files) {
        store.dispatch(uploadToLibrary(files));
    }

    /** Files dragged anywhere onto the page are uploaded; the drop zone lights up meanwhile. */
    _drop() {
        this._fileDrop = this._fileDrop ?? fileDrop((dragging) => this._dragged(dragging), (files) => this._upload(files));
        return this._fileDrop;
    }

    _dragged(dragging) {
        this._dragging = dragging;
        this.triggerViewUpdate();
    }

    async _open(media) {
        const result = await mediaDetailDialog(media, siteViews(this.state.site), mayChange(this.state.changeable, media));
        if (result) {
            store.dispatch(mediumChanged({ deleted: result === 'deleted', name: media.fileName }));
            store.dispatch(loadLibrary());
        }
    }

    _content() {
        const { loading, media, site, loadError } = this.state;
        if (loading) {
            return spinner();
        }
        if (media.length === 0) {
            // not known whether there are any: the error above says so
            if (loadError) {
                return '';
            }
            return html`<div class="pf-empty">${get('media.empty')}</div>`;
        }
        return mediaGrid(media, { language: site?.defaultLanguage ?? 'de', onPick: (medium) => this._open(medium) });
    }

    view() {
        const { busy, message, errors, loadError } = this.state;
        const drop = this._drop();
        return html`
            <div class="pf-page" @dragenter="${drop.enter}" @dragover="${drop.over}" @dragleave="${drop.leave}" @drop="${drop.drop}">
                ${pageHeader(get('media.title'), get('media.subtitle'))}
                ${dropZone({ id: 'cayu-media-upload', active: this._dragging, hint: get('media.drop.hint'), onFiles: (files) => this._upload(files) })}
                <div aria-live="polite">
                    ${busy ? html`<div class="pf-banner pf-banner--info">${get('media.uploading')}</div>` : ''}
                    <cayu-notice .message="${message ? get(message.key, message.values) : null}"></cayu-notice>
                </div>
                ${errorBanner([infoText(loadError), ...errors.map(uploadErrorText)].filter(Boolean))}
                ${this._content()}
            </div>
        `;
    }
}

customElements.define('cayu-media-page', MediaPage);
