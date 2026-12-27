import { html } from '../../../libs/lit-html.js';
import { get } from '../../../App.js';
import store from '../../../store/Store.js';
import { loadLibrary, uploadToLibrary } from '../control/MediaRequests.js';
import { selectMedia } from '../entity/MediaSlice.js';
import { MEDIA_KINDS } from '../entity/MediaFiles.js';
import { mediaGrid } from './MediaGrid.js';
import { dropZone, fileDrop, uploadErrorText } from './UploadButton.js';
import { openDialog } from '../../../shared/components/Dialog.js';
import { errorBanner, spinner } from '../../../shared/components/PageParts.js';
import { infoText } from '../../../shared/utils/errorText.js';
import { icon } from '../../../shared/icons.js';

// the x icon in the dialog header reads at 20 px like the other header icons of the admin
const CLOSE_ICON_SIZE = 20;

/**
 * Choose a medium of one kind (image, video, captions — see MEDIA_KINDS) from the library, or upload a new one right
 * here. Resolves the media id, or null. The media and an upload running are those of the library in the store (media);
 * only whether a file is dragged over it stays here.
 */
export function pickMedia({ language, kind = 'image' }) {
    const { matches, accept } = MEDIA_KINDS[kind];
    return openDialog(({ close, draw }) => {
        let dragging = false;
        // the errors of the library are shown only once something was uploaded here (not old ones of the media page)
        let uploadedHere = false;
        const upload = async (files) => {
            uploadedHere = true;
            const done = await store.dispatch(uploadToLibrary(files));
            // only a mistake in the code would end up here (uploadToLibrary)
            if (done.error) {
                return;
            }
            const { ids, errors } = done.payload;
            // one new file: that is the choice
            if (ids.length === 1 && errors.length === 0) {
                close(ids[0]);
            }
        };
        const drop = fileDrop((active) => { dragging = active; draw(); }, upload);
        const chooseFrom = (items, { loading, loadError }) => {
            if (items.length > 0) {
                return mediaGrid(items, { language, onPick: (media) => close(media.id) });
            }
            if (loading) {
                return spinner();
            }
            // not known whether there are any: the error above says so
            if (loadError) {
                return '';
            }
            return html`<div class="pf-empty">${get('media.empty')}</div>`;
        };
        const view = () => {
            const { busy, loading, loadError } = store.getState().media;
            const errors = uploadedHere ? store.getState().media.errors : [];
            const items = selectMedia(store.getState().media).filter(matches);
            return html`
            <div class="pf-dialog-scrim">
                <div class="pf-dialog cayu-media-picker" role="dialog" aria-modal="true" aria-labelledby="cayu-picker-title"
                    @dragenter="${drop.enter}" @dragover="${drop.over}" @dragleave="${drop.leave}" @drop="${drop.drop}">
                    <div class="pf-dialog__header">
                        <h2 class="pf-dialog__title" id="cayu-picker-title">${get(`media.pick.${kind}`)}</h2>
                        <button type="button" class="pf-icon-btn" aria-label="${get('common.close')}" title="${get('common.close')}"
                            @click="${() => close(null)}">${icon('x', CLOSE_ICON_SIZE)}</button>
                    </div>
                    ${dropZone({ id: 'cayu-picker-upload', accept, active: dragging, hint: get(`media.drop.hints.${kind}`), onFiles: upload })}
                    <div aria-live="polite">${busy ? html`<div class="pf-banner pf-banner--info">${get('media.uploading')}</div>` : ''}</div>
                    ${errorBanner([infoText(loadError), ...errors.map(uploadErrorText)].filter(Boolean))}
                    ${chooseFrom(items, { loading, loadError })}
                    <div class="pf-dialog__actions">
                        <button type="button" class="pf-btn pf-btn--text" @click="${() => close(null)}">${get('common.cancel')}</button>
                    </div>
                </div>
            </div>
        `;
        };
        const unsubscribe = store.subscribe(draw);
        store.dispatch(loadLibrary());
        return { view, focus: '.pf-btn--text', closed: unsubscribe };
    });
}
